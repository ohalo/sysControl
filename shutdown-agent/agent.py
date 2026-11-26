#!/usr/bin/env python3
"""shutdown-agent: 局域网远程关机 Agent (Windows / macOS 通用)"""
import hmac
import ipaddress
import json
import logging
import platform
import socket
import subprocess
import sys
import threading
import time
from collections import defaultdict, deque
from functools import wraps
from pathlib import Path

from flask import Flask, jsonify, request

AGENT_VERSION = "1.0.0"
BASE_DIR = Path(__file__).resolve().parent
CONFIG_FILE = BASE_DIR / "config.json"

DEFAULT_CONFIG = {
    "token": "change-me-to-a-random-string",
    "host": "0.0.0.0",
    "port": 5000,
    "allow_networks": ["192.168.0.0/16", "10.0.0.0/8", "172.16.0.0/12", "127.0.0.1/32"],
    "force_close_apps": False,          # Windows 专用：/f 强制关闭应用
    "shutdown_delay_seconds": 1,        # 先返回 HTTP 200，再执行关机
    "enable_mdns": True,
    "health_requires_token": False,     # /health 是否也要 token
}


# ---------- 配置 ----------
def load_config() -> dict:
    if not CONFIG_FILE.exists():
        CONFIG_FILE.write_text(
            json.dumps(DEFAULT_CONFIG, indent=2, ensure_ascii=False), encoding="utf-8"
        )
        print(f"已生成默认配置 {CONFIG_FILE}，请修改 token 后重新启动。")
        sys.exit(1)
    with CONFIG_FILE.open(encoding="utf-8") as f:
        cfg = json.load(f)
    return {**DEFAULT_CONFIG, **cfg}


def setup_logging():
    handlers = []
    if sys.stderr is not None:          # pythonw 下 stderr 为 None
        handlers.append(logging.StreamHandler())
    try:
        handlers.append(logging.FileHandler(BASE_DIR / "agent.log", encoding="utf-8"))
    except Exception:
        pass
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(message)s",
        handlers=handlers,
    )


CONFIG = load_config()
TOKEN = str(CONFIG["token"])

# 短密码防爆破：同一 IP 在窗口期内累计错 AUTH_FAIL_LIMIT 次后，锁一个窗口期
AUTH_FAIL_LIMIT = 5
AUTH_FAIL_WINDOW = 60.0
_auth_failures = defaultdict(deque)   # ip -> deque[失败时间戳]


def record_auth_fail(ip: str):
    now = time.time()
    q = _auth_failures[ip]
    q.append(now)
    while q and now - q[0] > AUTH_FAIL_WINDOW:
        q.popleft()


def auth_throttled(ip: str) -> bool:
    now = time.time()
    q = _auth_failures.get(ip)
    if not q:
        return False
    while q and now - q[0] > AUTH_FAIL_WINDOW:
        q.popleft()
    return len(q) >= AUTH_FAIL_LIMIT


ALLOWED_NETS = []
for n in CONFIG["allow_networks"]:
    try:
        ALLOWED_NETS.append(ipaddress.ip_network(n, strict=False))
    except ValueError:
        logging.warning("忽略非法网段: %s", n)

app = Flask(__name__)
_shutdown_started = threading.Event()


# ---------- 鉴权 ----------
def normalize_ip(ip_str: str):
    try:
        ip = ipaddress.ip_address(ip_str)
    except ValueError:
        return None
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped:
        ip = ip.ipv4_mapped
    return ip


def client_allowed() -> bool:
    ip = normalize_ip(request.remote_addr or "")
    if ip is None:
        return False
    for net in ALLOWED_NETS:
        if ip.version == net.version and ip in net:
            return True
    return False


def token_ok() -> bool:
    supplied = request.headers.get("X-Token", "")
    return hmac.compare_digest(supplied.encode(), TOKEN.encode())


def require_auth(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        ip = request.remote_addr or ""
        if auth_throttled(ip):
            logging.warning("鉴权失败过多，限速拒绝 %s", ip)
            return jsonify(ok=False, error="too many auth failures, retry later"), 429
        if not client_allowed():
            logging.warning("拒绝来源 IP: %s", ip)
            return jsonify(ok=False, error="ip not allowed"), 403
        if not token_ok():
            record_auth_fail(ip)
            logging.warning("Token 错误，来源 %s", ip)
            return jsonify(ok=False, error="bad token"), 401
        return fn(*args, **kwargs)
    return wrapper


# ---------- 关机 ----------
def build_shutdown_command() -> list:
    system = platform.system()
    if system == "Windows":
        cmd = ["shutdown", "/s", "/t", "0"]
        if CONFIG.get("force_close_apps"):
            cmd.append("/f")
        return cmd
    # macOS / Linux：sudo -n 不等待密码，未配置 NOPASSWD 会立即失败
    return ["sudo", "-n", "/sbin/shutdown", "-h", "now"]


# ---------- 关机前置检查 ----------
# macOS 下关机要过 sudo；没配 NOPASSWD 时命令会失败，必须在应答前就查出来，
# 否则 App 收到 200 却什么都没发生
SUDO_HINT = (
    "这台电脑未授权免密关机。请在终端执行："
    'echo "$(whoami) ALL=(ALL) NOPASSWD: /sbin/shutdown" '
    "| sudo tee /etc/sudoers.d/shutdown-agent >/dev/null "
    "&& sudo chmod 440 /etc/sudoers.d/shutdown-agent"
)
READY_TTL = 30.0
_ready_cache = {"at": 0.0, "ready": False, "reason": ""}


def check_shutdown_ready():
    """这台机器此刻能否免交互关机。Windows 普通用户本来就可以，macOS 取决于 sudoers。"""
    if platform.system() != "Darwin":
        return True, ""
    try:
        # -n 不等密码；NOPASSWD 生效时 -l 无需密码即可列出，否则立即失败
        r = subprocess.run(
            ["sudo", "-n", "-l", "/sbin/shutdown"],
            capture_output=True, text=True, timeout=5,
        )
    except Exception as e:
        return False, f"sudo 检查异常: {e}"
    if r.returncode == 0:
        return True, ""
    return False, SUDO_HINT


def shutdown_ready(use_cache=True):
    now = time.time()
    if use_cache and now - _ready_cache["at"] < READY_TTL:
        return _ready_cache["ready"], _ready_cache["reason"]
    ready, reason = check_shutdown_ready()
    _ready_cache.update(at=now, ready=ready, reason=reason)
    return ready, reason


def execute_shutdown():
    cmd = build_shutdown_command()
    logging.info("执行关机命令: %s", cmd)
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=30)
    except Exception:
        logging.exception("关机命令执行失败")
        _shutdown_started.clear()
        return
    if r.returncode != 0:
        detail = (r.stderr or r.stdout or "").strip()
        logging.error("关机命令失败(exit=%s): %s", r.returncode, detail or "无输出")
        # 失败就解锁：配置修好后能重试，而不是永久停在 already shutting down
        _shutdown_started.clear()
    else:
        logging.info("关机命令已执行")


def schedule_shutdown() -> bool:
    if _shutdown_started.is_set():
        return False
    _shutdown_started.set()
    delay = max(0.0, float(CONFIG.get("shutdown_delay_seconds", 1)))
    t = threading.Timer(delay, execute_shutdown)
    t.daemon = True
    t.start()
    return True


# ---------- 路由 ----------
@app.get("/health")
def health():
    if not client_allowed():
        return jsonify(ok=False, error="ip not allowed"), 403
    if CONFIG.get("health_requires_token") and not token_ok():
        return jsonify(ok=False, error="bad token"), 401
    ready, reason = shutdown_ready()
    return jsonify(
        ok=True,
        name=socket.gethostname(),
        platform=platform.system(),
        version=AGENT_VERSION,
        shutdown_ready=ready,
        shutdown_error=reason,
    )


@app.post("/shutdown")
@require_auth
def shutdown():
    # 每次关机请求都现查权限，不吃缓存：宁可多花几十毫秒，也不能回了 200 却关不了
    ready, reason = shutdown_ready(use_cache=False)
    if not ready:
        logging.error("拒绝关机请求：%s", reason)
        return jsonify(ok=False, error=reason), 503
    scheduled = schedule_shutdown()
    if not scheduled:
        return jsonify(ok=True, message="already shutting down"), 200
    logging.info("收到关机请求，来源 %s", request.remote_addr)
    return jsonify(ok=True, message="shutdown scheduled",
                   delay=CONFIG.get("shutdown_delay_seconds", 1))


# ---------- mDNS ----------
def get_local_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except Exception:
        return "127.0.0.1"
    finally:
        s.close()


def start_mdns(port: int):
    if not CONFIG.get("enable_mdns"):
        return None
    try:
        from zeroconf import ServiceInfo, Zeroconf
    except ImportError:
        logging.warning("未安装 zeroconf，跳过 mDNS 广播")
        return None

    ip = get_local_ip()
    host = socket.gethostname()
    info = ServiceInfo(
        "_shutdown._tcp.local.",
        f"{host}._shutdown._tcp.local.",
        addresses=[socket.inet_aton(ip)],
        port=port,
        properties={"platform": platform.system(), "host": host, "version": AGENT_VERSION},
        server=f"{host}.local.",
    )
    zc = Zeroconf()
    try:
        zc.register_service(info)
    except Exception:
        # mDNS 失败不应拖垮整个 Agent，App 端还有手动添加 IP 的兜底
        zc.close()
        logging.exception("mDNS 注册失败，App 需手动添加设备")
        return None
    logging.info("mDNS 已注册: %s:%s (%s)", ip, port, host)
    return zc


def main():
    setup_logging()
    if TOKEN == DEFAULT_CONFIG["token"]:
        logging.warning("警告：仍在使用默认 token，请修改 config.json")
    if not TOKEN.isascii():
        # HTTP 头按 ISO-8859-1 传输，非 ASCII token 会被破坏导致永远校验失败
        logging.warning("警告：token 含非 ASCII 字符，请改用字母/数字组成的随机串")
    if len(TOKEN) < 8:
        logging.warning("token 仅 %d 位：已有失败限速保护，仍建议用 8 位以上、不易被猜的密码", len(TOKEN))
    ready, reason = shutdown_ready()
    if not ready:
        logging.warning("关机不可用：%s", reason)
    zc = start_mdns(int(CONFIG["port"]))
    try:
        app.run(host=CONFIG["host"], port=int(CONFIG["port"]),
                threaded=True, debug=False, use_reloader=False)
    finally:
        if zc is not None:
            try:
                zc.unregister_all_services()
                zc.close()
            except Exception:
                pass


if __name__ == "__main__":
    main()
