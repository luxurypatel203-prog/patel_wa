// Meta calls the custom callback URL (config.webhookPath):
//   GET  once, to verify it (hub.challenge)
//   POST for every incoming message and status update
import crypto from 'node:crypto'
import express from 'express'
import { config } from './config.js'
import { handleWebhookValue } from './inbox.js'
import { handleCallWebhook } from './calls.js'

export const webhookRouter = express.Router()

webhookRouter.get(config.webhookPath, (req, res) => {
  const expected = config.whatsapp.verifyToken
  const given = String(req.query['hub.verify_token'] || '')
  if (expected && req.query['hub.mode'] === 'subscribe' && given.length === expected.length &&
      crypto.timingSafeEqual(Buffer.from(given), Buffer.from(expected))) {
    console.log('[webhook] verified by Meta')
    return res.type('text/plain').send(String(req.query['hub.challenge'] || ''))
  }
  res.sendStatus(403)
})

webhookRouter.post(config.webhookPath, express.raw({ type: '*/*', limit: '5mb' }), async (req, res) => {
  const raw = Buffer.isBuffer(req.body) ? req.body : Buffer.from('')

  if (!signatureIsValid(raw, req.get('x-hub-signature-256'))) {
    console.warn('[webhook] rejected: bad signature')
    return res.sendStatus(401)
  }

  let body
  try { body = JSON.parse(raw.toString('utf8')) } catch { return res.sendStatus(400) }

  // Answer fast; Meta retries if we are slow.
  res.json({ ok: true })

  for (const entry of body.entry || []) {
    for (const change of entry.changes || []) {
      if (change.field === 'messages') {
        try {
          await handleWebhookValue(change.value || {})
        } catch (e) {
          console.error('[webhook] failed to handle messages payload:', e)
        }
      } else if (change.field === 'calls') {
        try {
          await handleCallWebhook(change.value || {})
        } catch (e) {
          console.error('[webhook] failed to handle calls payload:', e)
        }
      }
    }
  }
})

function signatureIsValid(raw, header) {
  const secret = config.whatsapp.appSecret
  if (!secret) return !config.isProduction // without an app secret, only allowed outside production
  if (!header) return false
  const expected = 'sha256=' + crypto.createHmac('sha256', secret).update(raw).digest('hex')
  return expected.length === header.length && crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(header))
}
