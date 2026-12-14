# Chat Inbox: WhatsApp Cloud API team inbox

- `server/` = **Node.js backend** (Express, SQLite, Socket.io real-time, Meta webhook)
- `web/` = **React web portal** (`web/dist` = ready-built portal, served by the server)

Ek hi command se server aur portal dono chalte hain: **http://localhost:8000**

---

## 1. Ek baar setup (Windows)

1. **Node.js 22.13 ya naya** chahiye. Check: PowerShell mein `node -v` chalao.
   Purana ho toh https://nodejs.org se LTS install karo.
2. Zip se naya setup kar rahe ho toh `server\.env.example` ki copy banao aur uska naam `settings.env` rakho (zip mein settings.env nahi hai, taaki aapki secret values kahin share na ho). `APP_SECRET_KEY` (32+ random characters) aur `WHATSAPP_VERIFY_TOKEN` (koi bhi random text) bhi khud bharna.
   Phir `server\settings.env` ko Notepad mein kholo aur ye khaali lines bharo:
   ```
   WHATSAPP_TOKEN=               naya permanent System User token
   WHATSAPP_APP_SECRET=          Meta App > App settings > Basic > App secret
   WHATSAPP_PHONE_NUMBER_ID=     WhatsApp > API Setup
   WHATSAPP_BUSINESS_ACCOUNT_ID= WhatsApp > API Setup
   ADMIN_EMAIL=                  portal login email
   ADMIN_PASSWORD=               portal login password (8+ characters)
   ```
   Baaki values (secret key, custom webhook path, verify token) pehle se bhari hain.
3. PowerShell mein:
   ```powershell
   cd $HOME\Documents\WA-Inbox\server
   npm install
   npm start
   ```
4. Browser mein **http://localhost:8000** kholo aur ADMIN_EMAIL / ADMIN_PASSWORD se login karo.

## 2. Callback URL (Meta webhook)

Server start hote hi window mein **Meta callback URL** print hota hai:

```
Callback URL = <aapka public HTTPS address> + WEBHOOK_PATH
Verify token = settings.env ka WHATSAPP_VERIFY_TOKEN
```

`WEBHOOK_PATH` custom hai (jaise `/wa/hook-e3aec649305c`). Chaho toh `settings.env` mein badal sakte ho, jaise `/sonu/whatsapp`.

Meta ko **public HTTPS** address chahiye, `localhost` nahi chalega.

**PC par testing (free, turant):**
```powershell
winget install Cloudflare.cloudflared
cloudflared tunnel --url http://localhost:8000
```
Ye `https://kuch-random-naam.trycloudflare.com` jaisa address dega. Callback URL:
`https://kuch-random-naam.trycloudflare.com/wa/hook-e3aec649305c`

Ye address har baar tunnel restart par badal jaata hai, phir Meta mein update karna padega.

**Permanent (live) ke liye:** VPS + apna domain, jaise `https://inbox.yourdomain.com`.
`settings.env` mein `APP_URL=https://inbox.yourdomain.com`.
Callback URL = `https://inbox.yourdomain.com/wa/hook-e3aec649305c`

**Meta mein kahan daalna hai:**
Meta App Dashboard > WhatsApp > Configuration > Webhook > Edit:
Callback URL aur Verify token daalo > **Verify and save** > Webhook fields mein **messages** ko Subscribe karo.

## 3. Roz ka use

- Server start: `cd $HOME\Documents\WA-Inbox\server` > `npm start`
- Window band karoge toh server band ho jaayega aur naye messages nahi aayenge (Meta kuch der retry karta hai).
- Data: `server\data\inbox.sqlite` (chats) aur `server\storage\` (photos/files). Inka backup rakhna.
- Naya staff login: portal se (admin) ya `npm run create-admin -- "Aman" aman@mail.com password123 agent`

## 4. Portal ka design badalna ho (developer)

```powershell
cd $HOME\Documents\WA-Inbox\web
npm install
npm run dev      # http://localhost:5173 (server bhi chalu hona chahiye)
npm run build    # naya web\dist banata hai, server khud use karega
```
Sirf UI dekhna ho bina server ke: `web\.env` file mein `VITE_DEMO=true`.

## 5. Live server (VPS) checklist

1. VPS par Node 22.13+, project upload, `server\settings.env` bharo, `NODE_ENV=production`
2. `npm install --omit=dev` > `npm install -g pm2` > `pm2 start npm --name inbox -- start` > `pm2 save`
3. Nginx reverse proxy (port 8000) + SSL (`certbot --nginx`). WebSocket ke liye `Upgrade` headers on rakho.
4. `APP_URL` = HTTPS domain, `CORS_ORIGINS` = same domain

## API (mobile app bhi yahi use karegi)

| Method | URL | Kaam |
|---|---|---|
| POST | `/api/login` | email, password > token |
| GET | `/api/conversations?filter=all\|unread\|mine\|unassigned\|expired&search=` | chat list |
| POST | `/api/conversations` | naye number se chat (phone, name) |
| GET/PATCH | `/api/conversations/:id` | detail / assign / resolve |
| POST | `/api/conversations/:id/read` | unread 0 + customer ko blue tick |
| GET | `/api/conversations/:id/messages?before=` | messages |
| POST | `/api/conversations/:id/messages` | `text` / `file`+`caption` / `template_id`+`params` / `note` |
| PATCH | `/api/contacts/:id` | name, labels, blocked |
| POST | `/api/contacts/:id/notes` | customer note |
| GET / POST | `/api/templates`, `/api/templates/sync` | templates |
| GET/POST/DELETE | `/api/quick-replies` | quick replies |
| GET/POST/PATCH | `/api/team` | staff logins (admin) |
| POST | `/api/devices` | mobile push token |

Real-time: Socket.io, `auth: { token }`, events `message.saved` aur `conversation.updated`.

## WhatsApp API ki limits

- Customer ke last message ke 24 ghante tak hi free-form reply. Uske baad sirf approved template (Meta charge karta hai). Portal ye khud handle karta hai.
- Phone ki purani chat history API se nahi aati.
