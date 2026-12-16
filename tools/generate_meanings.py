#!/usr/bin/env python3
"""Pre-write Lumina 'Meanings' (verse study discussions) with an AI model.

Runs in GitHub Actions. Writes one JSON file per chapter:
  <out>/<Book_Name>/<chapter>.json  ->  {"book","chapter","source","model","v": {"1": "...", ...}}
Already-written verses are skipped, so the job can be re-run to resume or extend.

Provider (first key found):
  MISTRAL_API_KEY     -> Mistral (free Experiment plan works; paced to ~1 request/second)
  OPENROUTER_API_KEY  -> OpenRouter (tries a free DeepSeek model, then paid DeepSeek)
  DEEPSEEK_API_KEY    -> DeepSeek direct
Optional env MODEL overrides the first model tried.
"""
import argparse, json, os, re, sys, time, threading
import urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor, as_completed

KJV_URL = "https://raw.githubusercontent.com/thiagobodruk/bible/master/json/en_kjv.json"
BOOKS = [  # Lumina's book names, canonical order (matches the KJV source order)
    "Genesis", "Exodus", "Leviticus", "Numbers", "Deuteronomy", "Joshua", "Judges", "Ruth",
    "1 Samuel", "2 Samuel", "1 Kings", "2 Kings", "1 Chronicles", "2 Chronicles", "Ezra", "Nehemiah",
    "Esther", "Job", "Psalms", "Proverbs", "Ecclesiastes", "Song of Solomon", "Isaiah", "Jeremiah",
    "Lamentations", "Ezekiel", "Daniel", "Hosea", "Joel", "Amos", "Obadiah", "Jonah", "Micah", "Nahum",
    "Habakkuk", "Zephaniah", "Haggai", "Zechariah", "Malachi", "Matthew", "Mark", "Luke", "John", "Acts",
    "Romans", "1 Corinthians", "2 Corinthians", "Galatians", "Ephesians", "Philippians", "Colossians",
    "1 Thessalonians", "2 Thessalonians", "1 Timothy", "2 Timothy", "Titus", "Philemon", "Hebrews",
    "James", "1 Peter", "2 Peter", "1 John", "2 John", "3 John", "Jude", "Revelation",
]
SYSTEM = "You are a careful, respectful Bible study companion who writes accurate, balanced commentary."

# Rough prices (USD per 1M tokens) only for the running cost estimate printed in the log
PRICE_IN, PRICE_OUT = 0.30, 1.20


def slug(book):
    return book.replace(" ", "_")


def ref_name(book):
    return "Psalm" if book == "Psalms" else book


def prompt_for(book, ch, verses, i):
    v = verses[i]
    before = " ".join(f"{j + 1}. {verses[j]}" for j in range(max(0, i - 2), i))
    after = " ".join(f"{j + 1}. {verses[j]}" for j in range(i + 1, min(len(verses), i + 3)))
    p = (f'Write a study discussion of about 450 words on {ref_name(book)} {ch}:{i + 1} (KJV wording):\n"{v}"\n\n')
    if before:
        p += f"Preceding verses: {before}\n"
    if after:
        p += f"Following verses: {after}\n"
    p += ("\nLength: 400-500 words. Never state the verse's numerical position in the chapter or book.\n"
          'Use these short section headings, each on its own line starting with "## ": Context, Key Words, Meaning, Cross-References, Reflection.\n'
          "Under Key Words, explain one or two important original-language (Hebrew/Aramaic/Greek) terms where helpful.\n"
          "Be faithful to the text and historically informed. Where Christian traditions understand the verse differently, "
          "briefly note the main views fairly without taking sides. Do not invent facts, dates or details.\n"
          'Write Bible references in full form such as "Romans 8:28".\n'
          "Write in warm, clear British English for an ordinary reader. Plain text only apart from the ## headings "
          "(no tables); no introduction or sign-off.")
    return p


class Provider:
    def __init__(self):
        self.min_gap = 0.0          # seconds between request starts (rate limit)
        self._next_start = 0.0
        self.extra_headers = {}
        if os.environ.get("MISTRAL_API_KEY"):
            self.name = "mistral"
            self.url = "https://api.mistral.ai/v1/chat/completions"
            self.key = os.environ["MISTRAL_API_KEY"]
            self.models = ["mistral-large-latest", "mistral-medium-latest", "mistral-small-latest",
                           "open-mistral-nemo", "ministral-8b-latest"]
            self.min_gap = 1.15      # free plan: 1 request per second
        elif os.environ.get("OPENROUTER_API_KEY"):
            self.name = "openrouter"
            self.url = "https://openrouter.ai/api/v1/chat/completions"
            self.key = os.environ["OPENROUTER_API_KEY"]
            self.models = ["deepseek/deepseek-v4-flash:free", "deepseek/deepseek-chat-v3-0324:free",
                           "deepseek/deepseek-v4-flash", "deepseek/deepseek-chat"]
            self.extra_headers = {"HTTP-Referer": "https://github.com/theboyjones-oss/lumina-bible", "X-Title": "Lumina Bible"}
        elif os.environ.get("DEEPSEEK_API_KEY"):
            self.name = "deepseek"
            self.url = "https://api.deepseek.com/chat/completions"
            self.key = os.environ["DEEPSEEK_API_KEY"]
            self.models = ["deepseek-v4-flash", "deepseek-chat"]
        else:
            sys.exit("No OPENROUTER_API_KEY or DEEPSEEK_API_KEY secret is set.")
        if os.environ.get("MODEL"):
            self.models.insert(0, os.environ["MODEL"])
        self.idx = 0
        self.lock = threading.Lock()
        self.tok_in = self.tok_out = 0

    def _pace(self):
        if not self.min_gap:
            return
        with self.lock:
            now = time.time()
            start = max(now, self._next_start)
            self._next_start = start + self.min_gap
        if start > now:
            time.sleep(start - now)

    def _call(self, model, prompt):
        self._pace()
        body = json.dumps({
            "model": model,
            "messages": [{"role": "system", "content": SYSTEM}, {"role": "user", "content": prompt}],
            "temperature": 0.6,
            "max_tokens": 1400,
        }).encode()
        req = urllib.request.Request(self.url, data=body, method="POST", headers={
            "Content-Type": "application/json",
            "Accept": "application/json",
            "Authorization": f"Bearer {self.key}",
            **self.extra_headers,
        })
        with urllib.request.urlopen(req, timeout=180) as r:
            data = json.loads(r.read().decode())
        msg = data["choices"][0]["message"]
        text = (msg.get("content") or "").strip()
        u = data.get("usage") or {}
        with self.lock:
            self.tok_in += u.get("prompt_tokens", 0)
            self.tok_out += u.get("completion_tokens", 0)
        return text

    def write(self, prompt):
        last = None
        for attempt in range(6):
            with self.lock:
                idx = self.idx
            if idx >= len(self.models):
                raise RuntimeError(f"No working model. Last error: {last}")
            model = self.models[idx]
            try:
                text = self._call(model, prompt)
                words = len(text.split())
                if text.count("## ") >= 3 and words >= 180:
                    return text, model
                last = f"short/unstructured reply ({words} words)"
            except urllib.error.HTTPError as e:
                detail = e.read().decode(errors="ignore")[:300]
                last = f"HTTP {e.code}: {detail}"
                tier_blocked = (e.code == 403 and re.search(r"tier|subscription|not available", detail, re.I)) or \
                               (e.code == 402 and self.name == "mistral")
                if tier_blocked or (e.code in (400, 404) and re.search(r"model|not.*(found|exist|valid)", detail, re.I)):
                    with self.lock:
                        if self.idx == idx:
                            print(f"  model {model} unavailable, trying next", flush=True)
                            self.idx += 1
                    continue
                if e.code in (401, 403):
                    raise RuntimeError(f"Key rejected: {last}")
                if e.code == 402:
                    raise RuntimeError(f"Out of credit: {last}")
                if e.code == 429 and self.name == "mistral":
                    with self.lock:
                        self._next_start = max(self._next_start, time.time() + 5)
                    time.sleep(5 + 5 * attempt)
                    continue
                if e.code == 429 and ":free" in model:
                    # free model busy or daily limit reached: move to the paid model
                    with self.lock:
                        if self.idx == idx and idx + 1 < len(self.models):
                            print(f"  {model} rate-limited, switching to {self.models[idx + 1]}", flush=True)
                            self.idx += 1
                    continue
            except Exception as e:  # network hiccup / timeout
                last = repr(e)
            time.sleep(min(60, 4 * (attempt + 1)))
        raise RuntimeError(last)


def parse_books(spec):
    if spec.strip().lower() in ("all", "*"):
        return list(BOOKS)
    out = []
    for part in spec.split(","):
        p = part.strip()
        if not p:
            continue
        if p.lower() in ("ot", "old testament"):
            out += BOOKS[:39]
            continue
        if p.lower() in ("nt", "new testament"):
            out += BOOKS[39:]
            continue
        m = re.match(r"^(.*?)(?:\s+(\d+)(?:-(\d+))?)?$", p)
        name = m.group(1).strip()
        hit = next((b for b in BOOKS if b.lower() == name.lower()), None)
        if not hit:
            sys.exit(f"Unknown book: {name}")
        if m.group(2):
            a, b = int(m.group(2)), int(m.group(3) or m.group(2))
            out.append((hit, a, b))
        else:
            out.append(hit)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--books", default="John")
    ap.add_argument("--out", default="content/meanings")
    ap.add_argument("--minutes", type=float, default=320)
    ap.add_argument("--workers", type=int, default=6)
    args = ap.parse_args()
    deadline = time.time() + args.minutes * 60

    raw = urllib.request.urlopen(KJV_URL, timeout=120).read().decode("utf-8-sig")
    kjv = json.loads(raw)
    assert len(kjv) == 66
    prov = Provider()
    print(f"Provider: {prov.name}, first model: {prov.models[0]}", flush=True)
    if prov.name == "mistral":
        print("Mistral free (Experiment) plan: cost is $0; the cost line below is what it would cost on paid rates.", flush=True)

    targets = []
    for item in parse_books(args.books):
        book, a, b = (item, None, None) if isinstance(item, str) else item
        chapters = kjv[BOOKS.index(book)]["chapters"]
        for ch in range(a or 1, (b or len(chapters)) + 1):
            if 1 <= ch <= len(chapters):
                targets.append((book, ch, chapters[ch - 1]))

    done_verses = new_verses = failed = 0
    stopped_early = False
    for book, ch, verses in targets:
        if time.time() > deadline:
            stopped_early = True
            break
        path = os.path.join(args.out, slug(book), f"{ch}.json")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        data = {"book": book, "chapter": ch, "source": "KJV", "v": {}}
        if os.path.exists(path):
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
        todo = [i for i in range(len(verses)) if str(i + 1) not in data["v"]]
        done_verses += len(verses) - len(todo)
        if not todo:
            continue
        with ThreadPoolExecutor(max_workers=args.workers) as ex:
            futs = {ex.submit(prov.write, prompt_for(book, ch, verses, i)): i for i in todo}
            for fut in as_completed(futs):
                i = futs[fut]
                try:
                    text, model = fut.result()
                    data["v"][str(i + 1)] = text
                    data["model"] = model
                    new_verses += 1
                except Exception as e:
                    failed += 1
                    print(f"  FAILED {book} {ch}:{i + 1}: {e}", flush=True)
                    if "Key rejected" in str(e) or "Out of credit" in str(e) or "No working model" in str(e):
                        ex.shutdown(wait=False, cancel_futures=True)
                        _save(path, data)
                        _summary(prov, new_verses, done_verses, failed, stopped_early=False, error=str(e))
                        sys.exit(1)
        _save(path, data)
        cost = prov.tok_in / 1e6 * PRICE_IN + prov.tok_out / 1e6 * PRICE_OUT
        print(f"{book} {ch}: {len(data['v'])}/{len(verses)} verses | new so far {new_verses} | est. cost ${cost:.3f}", flush=True)

    _summary(prov, new_verses, done_verses, failed, stopped_early)


def _save(path, data):
    data["v"] = dict(sorted(data["v"].items(), key=lambda kv: int(kv[0])))
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))


def _summary(prov, new, already, failed, stopped_early, error=None):
    cost = prov.tok_in / 1e6 * PRICE_IN + prov.tok_out / 1e6 * PRICE_OUT
    lines = [
        f"New Meanings written: {new}",
        f"Already done (skipped): {already}",
        f"Failed: {failed}",
        f"Tokens in/out: {prov.tok_in:,} / {prov.tok_out:,}",
        f"Rough cost at ${PRICE_IN}/${PRICE_OUT} per 1M tokens (free models cost $0): ${cost:.2f}",
        f"Stopped because of an error: {error}" if error else
        ("Stopped at the time limit - run again to continue." if stopped_early else "Finished."),
    ]
    print("\n".join(lines), flush=True)
    summ = os.environ.get("GITHUB_STEP_SUMMARY")
    if summ:
        with open(summ, "a") as f:
            f.write("## Lumina Meanings\n\n" + "\n".join(f"- {x}" for x in lines) + "\n")


if __name__ == "__main__":
    main()
