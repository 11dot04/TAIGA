// Writes the stories the app asks for.
// Runs from GitHub Actions every few minutes: reads storyRequests with status "pending",
// asks an AI model to write the chronicle from the facts the app sent, and saves it to stories/{matchId}.
//
// Secrets (GitHub repo settings): FIREBASE_SERVICE_ACCOUNT (the JSON key) and one of
// ANTHROPIC_API_KEY (Claude) or GEMINI_API_KEY (Gemini). Optional variable STORY_MODEL.

import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const SYSTEM = readFileSync(join(here, 'system-prompt.md'), 'utf8');

const ANTHROPIC_KEY = process.env.ANTHROPIC_API_KEY || '';
const GEMINI_KEY = process.env.GEMINI_API_KEY || '';
const MODEL_OVERRIDE = (process.env.STORY_MODEL || '').trim();
const MAX_PER_RUN = 4;
const STALE_MS = 10 * 60 * 1000;

export async function writeWithClaude(facts) {
  const model = MODEL_OVERRIDE || 'claude-sonnet-5-5';
  const res = await fetch('https://api.anthropic.com/v1/messages', {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-api-key': ANTHROPIC_KEY, 'anthropic-version': '2023-06-01' },
    body: JSON.stringify({ model, max_tokens: 1500, system: SYSTEM, messages: [{ role: 'user', content: facts }] }),
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(`Claude ${res.status}: ${JSON.stringify(json).slice(0, 300)}`);
  const text = (json.content || []).filter((b) => b.type === 'text').map((b) => b.text).join('');
  return { text, model, info: `stop=${json.stop_reason} out=${json.usage?.output_tokens}` };
}

async function geminiCall(model, facts, extraConfig) {
  const res = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-goog-api-key': GEMINI_KEY },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: SYSTEM }] },
      contents: [{ role: 'user', parts: [{ text: facts }] }],
      // Gemini's "thinking" counts against this limit, so it has to be generous or the story gets squeezed out
      generationConfig: { maxOutputTokens: 8192, temperature: 0.9, ...extraConfig },
    }),
  });
  const json = await res.json().catch(() => ({}));
  return { res, json };
}

export async function writeWithGemini(facts) {
  const models = [MODEL_OVERRIDE, 'gemini-3.5-flash', 'gemini-2.5-flash'].filter(Boolean);
  let lastError = '';
  for (const model of models) {
    // first without touching the thinking settings; if the answer comes back empty, once more with thinking switched off
    for (const extra of [{}, { thinkingConfig: { thinkingBudget: 0 } }]) {
      const { res, json } = await geminiCall(model, facts, extra);
      if (!res.ok) {
        lastError = `Gemini ${model} ${res.status}: ${JSON.stringify(json).slice(0, 300)}`;
        if (res.status === 404) break; // no such model: try the next one
        if (res.status === 400 && Object.keys(extra).length) break;
        if (res.status === 400) continue; // maybe the model dislikes a setting: retry with thinking off
        throw new Error(lastError);
      }
      const cand = json.candidates?.[0];
      const text = (cand?.content?.parts || []).filter((p) => !p.thought).map((p) => p.text || '').join('');
      const info = `finish=${cand?.finishReason} block=${json.promptFeedback?.blockReason || '-'} tokens=${JSON.stringify(json.usageMetadata || {})}`;
      console.log(`Gemini ${model}: ${text.length} characters back (${info})`);
      if (splitStory(text).body.length >= 40) return { text, model, info };
      lastError = `Gemini ${model} gave an empty or very short answer (${info})`;
    }
  }
  throw new Error(lastError || 'Gemini gave no answer');
}

/** "TITLE: ..." on the first line, then the body. */
export function splitStory(raw) {
  const clean = String(raw || '').replace(/\r/g, '').replace(/\*\*/g, '').trim();
  const m = clean.match(/^TITLE:\s*(.+?)\s*(?:\n+|$)([\s\S]*)$/i);
  const title = (m ? m[1] : '').replace(/^["“]+|["”.]+$/g, '').slice(0, 80);
  const body = (m ? m[2] : clean).replace(/\*\*|__|^#+\s*/gm, '').trim();
  return { title, body };
}

export function buildRequest(facts) {
  return { system: SYSTEM, user: String(facts) };
}

async function main() {
  if (!ANTHROPIC_KEY && !GEMINI_KEY) {
    console.log('No ANTHROPIC_API_KEY or GEMINI_API_KEY set: nothing to do.');
    return;
  }
  if (!process.env.FIREBASE_SERVICE_ACCOUNT) {
    console.log('No FIREBASE_SERVICE_ACCOUNT set: nothing to do.');
    return;
  }
  const { default: admin } = await import('firebase-admin');
  admin.initializeApp({ credential: admin.credential.cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT)) });
  const db = admin.firestore();

  const now = Date.now();
  const pending = await db.collection('storyRequests').where('status', '==', 'pending').limit(MAX_PER_RUN).get();
  const stuck = await db.collection('storyRequests').where('status', '==', 'writing').limit(MAX_PER_RUN).get();
  const jobs = [...pending.docs, ...stuck.docs.filter((d) => now - (d.get('startedAt') || 0) > STALE_MS)].slice(0, MAX_PER_RUN);
  if (!jobs.length) {
    console.log('No story requests waiting.');
    return;
  }

  for (const doc of jobs) {
    const ref = doc.ref;
    try {
      await ref.update({ status: 'writing', startedAt: Date.now() });
      const facts = String(doc.get('facts') || '');
      if (facts.length < 20) throw new Error('request has no facts');
      const { text, model, info } = ANTHROPIC_KEY ? await writeWithClaude(facts) : await writeWithGemini(facts);
      const { title, body } = splitStory(text);
      if (body.length < 40) throw new Error(`the model returned almost nothing (${info || 'no details'})`);
      await db.collection('stories').doc(doc.id).set({
        title,
        text: body,
        model,
        hash: String(doc.get('hash') || ''),
        by: String(doc.get('by') || ''),
        at: Date.now(),
      });
      await ref.update({ status: 'done', finishedAt: Date.now() });
      console.log(`Wrote story ${doc.id} with ${model}.`);
    } catch (e) {
      console.error(`Story ${doc.id} failed:`, e.message);
      await ref.update({ status: 'error: ' + String(e.message).slice(0, 200), finishedAt: Date.now() }).catch(() => {});
    }
  }
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  main().catch((e) => {
    console.error(e);
    process.exit(1);
  });
}
