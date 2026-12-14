@echo off
title Chat Inbox Tunnel (public HTTPS address for Meta)

set "CF="
where cloudflared >nul 2>nul && set "CF=cloudflared"
if not defined CF if exist "%ProgramFiles(x86)%\cloudflared\cloudflared.exe" set "CF=%ProgramFiles(x86)%\cloudflared\cloudflared.exe"
if not defined CF if exist "%ProgramFiles%\cloudflared\cloudflared.exe" set "CF=%ProgramFiles%\cloudflared\cloudflared.exe"

if not defined CF (
  echo  cloudflared install ho raha hai...
  winget install --id Cloudflare.cloudflared -e --accept-source-agreements --accept-package-agreements
  echo.
  echo  Install ho gaya. Ye window band karke start-tunnel.bat dobara chalao.
  pause
  exit /b 0
)

echo.
echo  Permanent Portal URL: https://wa.luxuryescortcallgirl.com
echo  Meta Callback URL:    https://wa.luxuryescortcallgirl.com/webhook/whatsapp
echo  Ye window khuli rakhna. Band karoge toh Meta tak messages nahi pahunchenge.
echo.
"%CF%" tunnel run wa-inbox
pause
