#!/bin/bash
# Linux（飞牛OS / Debian 系 NAS）一键安装：venv + 依赖 + systemd 开机自启
# 用法：./start_linux.sh
set -e
cd "$(dirname "$0")"

SERVICE_NAME="shutdown-agent"

echo "[1/5] 安装系统依赖（需要 sudo）..."
sudo apt-get update -qq
sudo apt-get install -y -qq python3-venv >/dev/null

echo "[2/5] 重建 venv 并安装依赖..."
# venv 不可跨平台拷贝（Mac 拷来的 .venv 在 Linux 上必然损坏），直接重建
rm -rf .venv
python3 -m venv .venv
./.venv/bin/pip install -q -r requirements.txt

# 首次运行：agent.py 会生成 config.json 并退出，提示用户改 token
if [ ! -f config.json ]; then
  ./.venv/bin/python agent.py || true
  echo ">>> 已生成 config.json，请设置 token 后重新运行本脚本。"
  exit 0
fi

echo "[3/5] 检查免密 sudo..."
if ! sudo -n -l /sbin/shutdown >/dev/null 2>&1; then
  echo "[警告] sudo -n 无法免密执行 /sbin/shutdown，关机请求会被拒绝(503)。"
  echo "       请先运行这一行(会要求输入登录密码):"
  echo "       echo \"\$(whoami) ALL=(ALL) NOPASSWD: /sbin/shutdown\" | sudo tee /etc/sudoers.d/shutdown-agent >/dev/null && sudo chmod 440 /etc/sudoers.d/shutdown-agent"
fi

echo "[4/5] 安装 systemd 服务（开机自启 + 崩溃自动重启）..."
sudo tee /etc/systemd/system/${SERVICE_NAME}.service >/dev/null <<EOF
[Unit]
Description=Shutdown Agent (LAN remote shutdown)
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=$(whoami)
WorkingDirectory=$PWD
ExecStart=$PWD/.venv/bin/python $PWD/agent.py
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF
sudo systemctl daemon-reload
sudo systemctl enable --now ${SERVICE_NAME}

echo "[5/5] 完成。验证："
PORT=$(./.venv/bin/python -c "import json;print(json.load(open('config.json'))['port'])")
echo "  curl http://127.0.0.1:$PORT/health"
echo "  服务状态: systemctl status ${SERVICE_NAME}"
echo "  查看日志: journalctl -u ${SERVICE_NAME} -f"
