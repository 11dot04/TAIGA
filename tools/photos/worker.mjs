// Gives every plan a photo for its ticket, from Unsplash. Runs on a schedule (see photos.yml).
// Secrets (GitHub repo settings): FIREBASE_SERVICE_ACCOUNT and UNSPLASH_ACCESS_KEY (the Access Key,
// never the Secret Key). The key stays here: the app only ever sees the finished photo link and the
// photographer's name, which is what Unsplash's guidelines ask us to show.

const KEY = process.env.UNSPLASH_ACCESS_KEY;
const MAX_PER_RUN = 10;

// What to search for, by what the plan is about
const TOPICS = [
  [/ludo/i, 'ludo board game'],
  [/pool|snooker|billiard/i, 'pool table billiards'],
  [/bingo/i, 'bingo'],
  [/cricket/i, 'cricket'],
  [/call of duty|cod\b|gaming|console|ps5/i, 'video game controller'],
  [/wwe|wrestl/i, 'wrestling ring'],
  [/chai|tea/i, 'chai tea'],
  [/biryani|dinner|lunch|food|eat|khana/i, 'dinner table friends'],
  [/movie|film|cinema/i, 'cinema'],
  [/cold|thand|rain|baarish|paani/i, 'rain street night'],
];
const NOISE = /\b(night|plan|match|rematch|season|session|aaj|raat|ka|ki|ke|the|a|an|of|and|for|real|0\d)\b/gi;

export function queryFor(title) {
  for (const [re, q] of TOPICS) if (re.test(title)) return q;
  const cleaned = title.replace(NOISE, ' ').replace(/[^\p{L}\p{N} ]/gu, ' ').replace(/\s+/g, ' ').trim();
  return cleaned ? `${cleaned} friends` : 'friends evening';
}

async function unsplash(path) {
  const res = await fetch(path.startsWith('http') ? path : `https://api.unsplash.com${path}`, {
    headers: { Authorization: `Client-ID ${KEY}`, 'Accept-Version': 'v1' },
  });
  if (res.status === 403 || res.status === 429) throw Object.assign(new Error('rate limit'), { limited: true });
  if (!res.ok) throw new Error(`Unsplash ${res.status}`);
  return res.json();
}

async function main() {
  if (!process.env.FIREBASE_SERVICE_ACCOUNT || !KEY) {
    console.log('FIREBASE_SERVICE_ACCOUNT or UNSPLASH_ACCESS_KEY is not set: nothing to do.');
    return;
  }
  const { default: admin } = await import('firebase-admin');
  admin.initializeApp({ credential: admin.credential.cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT)) });
  const snap = await admin.firestore().collection('plans').get();
  const todo = snap.docs.filter((d) => !d.get('photoTried') && d.get('t')).slice(0, MAX_PER_RUN);
  console.log(`${todo.length} plan(s) waiting for a photo.`);
  for (const doc of todo) {
    const title = String(doc.get('t'));
    try {
      const q = queryFor(title);
      const found = await unsplash(`/search/photos?query=${encodeURIComponent(q)}&per_page=5&orientation=landscape&content_filter=high`);
      const pick = found.results?.[0];
      if (!pick) {
        await doc.ref.update({ photoTried: true });
        console.log(`No photo for "${title}" (searched "${q}").`);
        continue;
      }
      // Unsplash asks for a ping to the download endpoint whenever a photo is used
      await unsplash(pick.links.download_location);
      const link = new URL(pick.user.links.html);
      link.searchParams.set('utm_source', 'taiga');
      link.searchParams.set('utm_medium', 'referral');
      await doc.ref.update({
        photoTried: true,
        photo: { url: pick.urls.small, by: pick.user.name, link: link.toString(), id: pick.id },
      });
      console.log(`"${title}": ${pick.id} by ${pick.user.name} (searched "${q}").`);
    } catch (e) {
      if (e.limited) { console.log('Unsplash rate limit reached: stopping until next run.'); break; }
      console.log(`Failed for "${title}": ${e.message}`);
    }
  }
}

main().catch((e) => { console.error(e); process.exit(1); });
