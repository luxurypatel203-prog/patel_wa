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
echo  Neeche "https://....trycloudflare.com" wala address aayega.
echo  Meta Callback URL = wo address + /wa/hook-e3aec649305c
echo  Ye window khuli rakhna. Band karoge toh Meta tak messages nahi pahunchenge.
echo.
"%CF%" tunnel --url http://localhost:8000
pause
