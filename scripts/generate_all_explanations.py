# scripts/generate_all_explanations.py
import os
import sys
import json
import time
from datetime import timedelta

# Ensure UTF-8 output on Windows consoles
try:
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
except Exception:
    pass

try:
    from llama_cpp import Llama
except ImportError:
    print('ERROR: llama_cpp is not installed. Run: pip install llama-cpp-python')
    sys.exit(1)

MODEL_PATH = 'qwen2.5-7b-instruct-q5_k_m.gguf'
OUTPUT_FILE = os.path.join('data', 'verse_explanations.json')
WWW_OUTPUT_FILE = os.path.join('www', 'data', 'verse_explanations.json')

if not os.path.exists(MODEL_PATH):
    print(f'ERROR: Model file not found at {MODEL_PATH}')
    print('Make sure qwen2.5-7b-instruct-q5_k_m.gguf is in the root folder.')
    sys.exit(1)

os.makedirs('data', exist_ok=True)
os.makedirs(os.path.join('www', 'data'), exist_ok=True)

# Load existing explanations (crash-proof resume)
explanations = {}
if os.path.exists(OUTPUT_FILE):
    try:
        with open(OUTPUT_FILE, 'r', encoding='utf-8') as f:
            explanations = json.load(f)
        print(f'Found existing progress: {len(explanations)} verses already completed.')
    except Exception as e:
        print('Warning reading existing explanations:', e)

def save_progress():
    temp_file = OUTPUT_FILE + '.tmp'
    with open(temp_file, 'w', encoding='utf-8') as f:
        json.dump(explanations, f, indent=2, ensure_ascii=False)
    if os.path.exists(OUTPUT_FILE):
        os.replace(temp_file, OUTPUT_FILE)
    else:
        os.rename(temp_file, OUTPUT_FILE)
    try:
        with open(WWW_OUTPUT_FILE, 'w', encoding='utf-8') as f:
            json.dump(explanations, f, indent=2, ensure_ascii=False)
    except Exception:
        pass

print('Scanning all scriptures in data/ ...')
verses_by_key = {}

def add_verse(rel, book, chap, ver, text):
    if not text or len(str(text).strip()) < 3:
        return
    rel_clean = str(rel).lower().replace(' ', '_')
    book_clean = str(book).lower().replace(' ', '_')
    chap_clean = str(chap).lower().replace(' ', '_')
    ver_clean = str(ver).lower().replace(' ', '_')
    key = f'{rel_clean}_{book_clean}_{chap_clean}_{ver_clean}'
    verses_by_key[key] = {
        'key': key,
        'religion': rel,
        'book': book,
        'chapter': str(chap),
        'verse': str(ver),
        'text': str(text).strip()
    }

# 1. Quran
quran_file = os.path.join('data', 'quran_v2.json')
if os.path.exists(quran_file):
    try:
        with open(quran_file, 'r', encoding='utf-8') as f:
            for s in json.load(f):
                for v in s.get('verses', []):
                    add_verse('Islam', 'Quran', s.get('id'), v.get('id'), v.get('translation') or v.get('text'))
    except Exception as e:
        print('Error reading quran_v2.json:', e)

# 2. Hadiths
hadiths_file = os.path.join('data', 'hadiths_v2.json')
if os.path.exists(hadiths_file):
    try:
        with open(hadiths_file, 'r', encoding='utf-8') as f:
            for h in json.load(f):
                add_verse('Islam', h.get('source', ''), h.get('chapter_no', 1), h.get('hadith_no', 1), h.get('text_en', ''))
    except Exception as e:
        print('Error reading hadiths_v2.json:', e)

# 3. Bible
bible_file = os.path.join('data', 'bible.json')
if os.path.exists(bible_file):
    try:
        with open(bible_file, 'r', encoding='utf-8') as f:
            bible = json.load(f)
            for b, chs in bible.items():
                if isinstance(chs, dict):
                    for c, vs in chs.items():
                        if isinstance(vs, dict):
                            for v, txt in vs.items():
                                add_verse('Christianity', b, c, v, txt)
    except Exception as e:
        print('Error reading bible.json:', e)

# 4. Gita
gita_file = os.path.join('data', 'gita.json')
if os.path.exists(gita_file):
    try:
        with open(gita_file, 'r', encoding='utf-8') as f:
            for g in json.load(f):
                if g.get('lang', '').lower() == 'english':
                    c = g.get('chapterNumber') or g.get('chapter') or 1
                    v = g.get('verseNumber') or g.get('verse_id') or 1
                    txt = g.get('description') or g.get('meaning') or g.get('text')
                    add_verse('Hinduism', 'Bhagavad Gita', c, v, txt)
    except Exception as e:
        print('Error reading gita.json:', e)

# 5. Hindu Books (Ramayana, Vedas, Upanishads, Mahabharata)
hb_file = os.path.join('data', 'hindu_books.json')
if os.path.exists(hb_file):
    try:
        with open(hb_file, 'r', encoding='utf-8') as f:
            hb = json.load(f)
            for b, chs in hb.items():
                if isinstance(chs, dict):
                    for c, vs in chs.items():
                        if isinstance(vs, dict):
                            for v, txt in vs.items():
                                add_verse('Hinduism', b, c, v, txt)
    except Exception as e:
        print('Error reading hindu_books.json:', e)

# 6. Sefaria (Judaism)
sefaria_file = os.path.join('data', 'sefaria.json')
if os.path.exists(sefaria_file):
    try:
        with open(sefaria_file, 'r', encoding='utf-8') as f:
            for item in json.load(f).get('verses', []):
                add_verse('Judaism', item.get('book', ''), item.get('chapter', ''), item.get('verse', ''), item.get('text', ''))
    except Exception as e:
        print('Error reading sefaria.json:', e)

# 7. Gurbani (Sikhism)
gurbani_file = os.path.join('data', 'gurbani.json')
if os.path.exists(gurbani_file):
    try:
        with open(gurbani_file, 'r', encoding='utf-8') as f:
            g = json.load(f)
            for bk in g.get('books', []):
                bname = bk.get('name', 'Guru Granth Sahib')
                for c, vs in bk.get('content', {}).items():
                    if isinstance(vs, dict):
                        for v, txt in vs.items():
                            add_verse('Sikhism', bname, c, v, txt)
    except Exception as e:
        print('Error reading gurbani.json:', e)

# 8. Buddhism
buddhism_file = os.path.join('data', 'buddhism.json')
if os.path.exists(buddhism_file):
    try:
        with open(buddhism_file, 'r', encoding='utf-8') as f:
            bud = json.load(f)
            books = bud.get('books', [])
            if isinstance(books, list):
                for bk in books:
                    bname = bk.get('name', 'Dhammapada')
                    for c, vs in bk.get('content', {}).items():
                        if isinstance(vs, dict):
                            for v, txt in vs.items():
                                add_verse('Buddhism', bname, c, v, txt)
    except Exception as e:
        print('Error reading buddhism.json:', e)

# 9. Philosophy
philosophy_file = os.path.join('data', 'philosophy.json')
if os.path.exists(philosophy_file):
    try:
        with open(philosophy_file, 'r', encoding='utf-8') as f:
            phil = json.load(f)
            books = phil.get('books', [])
            if isinstance(books, list):
                for bk in books:
                    bname = bk.get('name', 'Philosophy')
                    for c, vs in bk.get('content', {}).items():
                        if isinstance(vs, dict):
                            for v, txt in vs.items():
                                add_verse('Philosophy', bname, c, v, txt)
    except Exception as e:
        print('Error reading philosophy.json:', e)

print(f'Total unique scripture verses indexed: {len(verses_by_key):,}')

# Order verses by Priority:
# Tier 1: Active feed rankings (Rank 100 -> 70)
# Tier 2: Master rankings (Rank 69 -> 0)
# Tier 3: All remaining verses
prioritized_keys = []
seen = set()

active_file = os.path.join('data', 'active_rankings.json')
if os.path.exists(active_file):
    try:
        with open(active_file, 'r', encoding='utf-8') as f:
            active = json.load(f)
            sorted_active = sorted(active.items(), key=lambda x: x[1], reverse=True)
            for k, _ in sorted_active:
                if k in verses_by_key and k not in seen:
                    prioritized_keys.append(k)
                    seen.add(k)
    except Exception as e:
        print('Warning reading active_rankings.json:', e)

rankings_file = os.path.join('data', 'rankings.json')
if os.path.exists(rankings_file):
    try:
        with open(rankings_file, 'r', encoding='utf-8') as f:
            rankings = json.load(f)
            sorted_rankings = sorted(rankings.items(), key=lambda x: x[1], reverse=True)
            for k, _ in sorted_rankings:
                if k in verses_by_key and k not in seen:
                    prioritized_keys.append(k)
                    seen.add(k)
    except Exception as e:
        print('Warning reading rankings.json:', e)

for k in verses_by_key:
    if k not in seen:
        prioritized_keys.append(k)
        seen.add(k)

pending = [verses_by_key[k] for k in prioritized_keys if k not in explanations]
total_count = len(prioritized_keys)
done_count = total_count - len(pending)

print(f'Prioritized Queue: {total_count:,} verses total.')
print(f'Already completed: {done_count:,} | Remaining to generate: {len(pending):,}')

if not pending:
    print('All verses already have individual explanations!')
    sys.exit(0)

# Detect CPU threads (leave 1 thread for OS so PC stays responsive)
threads = max(1, (os.cpu_count() or 4) - 1)
print(f'\nLoading Qwen 7B model {MODEL_PATH} on {threads} CPU threads...')
t_start_model = time.time()
llm = Llama(model_path=MODEL_PATH, n_ctx=1024, n_threads=threads, verbose=False)
print(f'Model loaded in {time.time() - t_start_model:.2f}s! Ready to generate.\n')

print('=' * 75)
print('  STARTING VERSE-BY-VERSE EXPLANATION GENERATOR')
print('  Auto-saves after EVERY verse. Press Ctrl+C anytime to pause.')
print('=' * 75)

start_time = time.time()
completed_this_session = 0

try:
    for item in pending:
        verse_ref = f"{item['religion']} - {item['book']} {item['chapter']}:{item['verse']}"
        verse_text = item['text'][:280]
        
        prompt = (
            f"Explain this spiritual verse simply in 2 short spaced-out paragraphs without academic jargon:\n"
            f"Verse: \"{verse_text}\" ({verse_ref})\n"
            f"Rules:\n"
            f"- Never use emojis.\n"
            f"- Put a blank line between the 2 paragraphs.\n"
            f"- Explain the specific meaning of these words and their practical life lesson.\n"
            f"- Keep it punchy, compassionate, and under 50 words total."
        )
        
        res = llm.create_chat_completion(
            messages=[
                {"role": "system", "content": "You are a compassionate teacher writing short, punchy, spaced-out spiritual reflections for everyday readers. Never use emojis."},
                {"role": "user", "content": prompt}
            ],
            max_tokens=85,
            temperature=0.7
        )
        
        content = res['choices'][0]['message']['content'].strip()
        
        explanations[item['key']] = {
            'religion': item['religion'],
            'book': item['book'],
            'chapter': item['chapter'],
            'verse': item['verse'],
            'text': item['text'],
            'meaning': content
        }
        
        completed_this_session += 1
        current_done = done_count + completed_this_session
        
        # Save every single verse for 100% crash safety
        save_progress()
        
        elapsed = time.time() - start_time
        speed = completed_this_session / elapsed if elapsed > 0 else 0
        rem_items = len(pending) - completed_this_session
        eta_seconds = rem_items / speed if speed > 0 else 0
        
        elapsed_str = str(timedelta(seconds=int(elapsed)))
        eta_str = str(timedelta(seconds=int(eta_seconds)))
        pct = (current_done / total_count) * 100
        
        bar_len = 20
        filled = int(bar_len * current_done // total_count)
        bar = '#' * filled + '-' * (bar_len - filled)
        
        # Keep reference display clean
        ref_short = verse_ref if len(verse_ref) <= 28 else verse_ref[:25] + '...'
        status_line = f'\r[{bar}] {pct:5.2f}% ({current_done:,}/{total_count:,}) | {speed*60:.1f} v/min | Elapsed: {elapsed_str} | ETA: {eta_str} | {ref_short:<28}'
        sys.stdout.write(status_line)
        sys.stdout.flush()

except KeyboardInterrupt:
    print('\n\n[PAUSED] Process paused by user. Saving all progress...')
finally:
    save_progress()
    print(f'\n[SAVED] Progress saved to {OUTPUT_FILE} and {WWW_OUTPUT_FILE}.')
    print(f'Total verses with explanations: {len(explanations):,}')
