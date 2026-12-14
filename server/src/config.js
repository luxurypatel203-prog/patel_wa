// All settings come from the .env file next to package.json.
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const env = process.env

function webhookPath(p) {
  p = (p || '/webhook/whatsapp').trim()
  return p.startsWith('/') ? p : '/' + p
}

export const config = {
  root,
  port: Number(env.PORT || 8000),
  appUrl: (env.APP_URL || `http://localhost:${env.PORT || 8000}`).replace(/\/$/, ''),
  jwtSecret: env.APP_SECRET_KEY || '',
  tursoUrl: (env.TURSO_DATABASE_URL || '').trim(),
  tursoAuthToken: (env.TURSO_AUTH_TOKEN || '').trim(),
  dbFile: path.resolve(root, env.DB_FILE || 'data/inbox.sqlite'),
  storageDir: path.resolve(root, env.STORAGE_DIR || 'storage'),
  webDist: path.resolve(root, env.WEB_DIST || '../web/dist'),
  corsOrigins: (env.CORS_ORIGINS || 'http://localhost:5173').split(',').map((s) => s.trim()).filter(Boolean),
  defaultCountryCode: env.DEFAULT_COUNTRY_CODE || '91',

  firebaseServiceAccountFile: env.FIREBASE_SERVICE_ACCOUNT_FILE
    ? path.resolve(root, env.FIREBASE_SERVICE_ACCOUNT_FILE)
    : path.resolve(root, 'firebase-service-account.json'),
  firebaseServiceAccountJson: env.FIREBASE_SERVICE_ACCOUNT_JSON || '',

  // Custom callback URL path for Meta, e.g. /wa/hook-7f3k
  webhookPath: webhookPath(env.WEBHOOK_PATH),

  whatsapp: {
    token: env.WHATSAPP_TOKEN || '',
    phoneNumberId: env.WHATSAPP_PHONE_NUMBER_ID || '',
    businessAccountId: env.WHATSAPP_BUSINESS_ACCOUNT_ID || '',
    appSecret: env.WHATSAPP_APP_SECRET || '',
    verifyToken: env.WHATSAPP_VERIFY_TOKEN || '',
    apiVersion: env.WHATSAPP_API_VERSION || 'v23.0',
    baseUrl: (env.WHATSAPP_BASE_URL || 'https://graph.facebook.com').replace(/\/$/, ''),
  },

  admin: {
    name: env.ADMIN_NAME || 'Admin',
    email: env.ADMIN_EMAIL || '',
    password: env.ADMIN_PASSWORD || '',
  },

  isProduction: env.NODE_ENV === 'production',
}

export function checkConfig() {
  const problems = []
  if (config.jwtSecret.length < 32) problems.push('APP_SECRET_KEY must be at least 32 characters')
  if (!config.whatsapp.token) problems.push('WHATSAPP_TOKEN is empty (sending will fail)')
  if (!config.whatsapp.phoneNumberId) problems.push('WHATSAPP_PHONE_NUMBER_ID is empty (sending will fail)')
  if (!config.whatsapp.appSecret) problems.push('WHATSAPP_APP_SECRET is empty (webhook signatures are NOT checked)')
  if (!config.whatsapp.verifyToken) problems.push('WHATSAPP_VERIFY_TOKEN is empty (Meta cannot verify the callback URL)')
  return problems
}
