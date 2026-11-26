@echo off
setlocal EnableExtensions
cd /d "%~dp0"

rem --- 1. 找 pythonw ---
set "PYW="
for /f "delims=" %%i in ('where pythonw 2^>nul') do if not defined PYW set "PYW=%%i"
if not defined PYW for /f "delims=" %%i in ('where pyw 2^>nul') do if not defined PYW set "PYW=%%i"
if not defined PYW (
  echo [错误] 未找到 Python。请从 python.org 安装 Python 3 并勾选 "Add Python to PATH"。
  pause
  exit /b 1
)

echo [1/3] 安装依赖...
python -m pip install -r requirements.txt || (echo [错误] pip 安装失败 & pause & exit /b 1)

echo [2/3] 创建开机自启快捷方式（shell:startup，pythonw 无窗口运行）...
powershell -NoProfile -Command "$ws = New-Object -ComObject WScript.Shell; $lnk = [IO.Path]::Combine($env:APPDATA,'Microsoft\Windows\Start Menu\Programs\Startup\ShutdownAgent.lnk'); $s = $ws.CreateShortcut($lnk); $s.TargetPath = '%PYW%'; $s.Arguments = '\"%~dp0agent.py\"'; $s.WorkingDirectory = '%~dp0'; $s.Save()"

echo [3/3] 防火墙放行 TCP 5000（仅专用网络）...
netsh advfirewall firewall add rule name="ShutdownAgent" dir=in action=allow protocol=TCP localport=5000 profile=private >nul 2>nul || echo [提示] 添加防火墙规则需要管理员权限。请以管理员身份重新运行本脚本，或在控制面板手动放行 5000 端口。

echo.
echo 完成。请编辑 config.json 设置 token 后，注销重登或手动启动一次 Agent 即可。
pause
