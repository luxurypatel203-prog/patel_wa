@echo off
title Chat Inbox Server
cd /d "%~dp0server"

where node >nul 2>nul
if errorlevel 1 (
  echo.
  echo  Node.js install nahi hai. https://nodejs.org se LTS install karo, phir ye file dobara chalao.
  pause
  exit /b 1
)

node -e "const [a,b]=process.versions.node.split('.').map(Number);if(a<22||(a===22&&b<13)){console.log('\n  Node '+process.versions.node+' purana hai. Node 22.13 ya naya chahiye (nodejs.org se LTS).');process.exit(1)}"
if errorlevel 1 (
  pause
  exit /b 1
)

if not exist node_modules (
  echo.
  echo  Pehli baar setup ho raha hai: npm install ...
  call npm install
  if errorlevel 1 (
    echo.
    echo  npm install fail hua. Upar ka error Claude ko bhejo.
    pause
    exit /b 1
  )
)

echo.
echo  Server start ho raha hai. Ye window khuli rakhna, band karoge toh server band ho jaayega.
echo  Portal: http://localhost:8000
echo.
call npm start
echo.
echo  Server band ho gaya. Upar ka error Claude ko bhejo.
pause
