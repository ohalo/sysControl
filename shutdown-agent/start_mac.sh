#!/bin/bash
# Mac 端一键安装：venv + 依赖 + config 引导 + LaunchAgent 安装。
# 前提：先配好免密 sudo（见 README 的 sudoers 一节）。
set -e
cd "$(dirname "$0")"

LABEL="com.shutdownagent.agent"
PLIST_SRC="$PWD/$LABEL.plist"
PLIST_DST="$HOME/Library/LaunchAgents/$LABEL.plist"

echo "[1/5] 创建 venv 并安装依赖..."
if [ ! -d .venv ]; then
  python3 -m venv .venv
fi
./.venv/bin/pip install -q -r requirements.txt

# 首次运行：agent.py 会生成 config.json 并退出，提示用户改 token
if [ ! -f config.json ]; then
  ./.venv/bin/python agent.py || true
  echo ">>> 已生成 config.json，请设置 token 后重新运行本脚本。"
  exit 0
fi

echo "[2/5] 检查免密 sudo..."
if ! sudo -n -l /sbin/shutdown >/dev/null 2>&1; then
  echo "[警告] sudo -n 无法免密执行 /sbin/shutdown，关机请求会被拒绝(503)。"
  echo "       请先运行这一行(会要求输入登录密码):"
  echo "       echo \"\$(whoami) ALL=(ALL) NOPASSWD: /sbin/shutdown\" | sudo tee /etc/sudoers.d/shutdown-agent >/dev/null && sudo chmod 440 /etc/sudoers.d/shutdown-agent"
fi

echo "[3/5] 渲染 LaunchAgent..."
mkdir -p "$HOME/Library/LaunchAgents"
launchctl unload "$PLIST_DST" 2>/dev/null || true
sed -e "s|/Users/youruser/shutdown-agent|$PWD|g" \
    -e "s|/usr/bin/python3|$PWD/.venv/bin/python|g" \
    "$PLIST_SRC" > "$PLIST_DST"

echo "[4/5] 启动 Agent..."
launchctl load "$PLIST_DST"

echo "[5/5] 完成。验证："
PORT=$(./.venv/bin/python -c "import json;print(json.load(open('config.json'))['port'])")
echo "  curl http://127.0.0.1:$PORT/health"
echo "  防火墙需放行该端口（系统设置 → 网络 → 防火墙 → 允许 .venv/bin/python 入站）"
