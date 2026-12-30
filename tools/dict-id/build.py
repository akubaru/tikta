#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Creates the word list of the Indonesian dictionary. See README.md for sources and usage."""
import argparse, collections, csv, gzip, math, pathlib, re, subprocess, sys, time
import msgpack

HERE = pathlib.Path(__file__).parent
WORD = re.compile(r"[a-z]+(?:-[a-z]+)*")
TOP = 222  # score of the most frequent word, higher values are only used for word pairs
SUFFIXES = ("nya", "lah", "kah", "pun", "ku", "mu", "kan", "an", "in", "i")
PREFIXES = ("ber", "ter", "meng", "mem", "men", "me", "peng", "pem", "pen", "pe", "se")
ACTIVE = ("me", "mem", "men", "meng", "meny", "menge")


def read_list(name):
    lines = (line.split("#")[0].strip() for line in open(HERE / name, encoding="utf-8"))
    return [line for line in lines if line]


def read_words(name):
    return [word for line in read_list(name) for word in line.split()]


def read_wordfreq(path):
    """buckets of words, each bucket is 1 cB less frequent than the previous one"""
    buckets = msgpack.load(gzip.open(path), raw=False)[1:]
    return {word: 10 ** (-i / 100) for i, bucket in enumerate(buckets) for word in bucket}


def read_subtitles(path):
    counts = {}
    for line in open(path, encoding="utf-8"):
        word, _, count = line.strip().partition(" ")
        if count:
            counts[word] = int(count)
    total = sum(counts.values())
    return counts, total


def spell_check(words, hunspell):
    """return the words accepted by the spelling dictionary"""
    result = subprocess.run(["hunspell", "-d", hunspell, "-l", "-i", "utf-8"], input="\n".join(words),
                            capture_output=True, text=True, check=True)
    return set(words) - set(result.stdout.split())


def is_reduplication(word):
    """e.g. anak-anak, sayur-mayur or berlari-lari, but not words with a wrong hyphen like bumi-mu"""
    parts = word.split("-")
    if len(parts) != 2 or min(map(len, parts)) < 3:
        return False
    a, b = parts
    return a[:3] == b[:3] or a[-3:] == b[-3:] or a.endswith(b[:4]) or b[:3] in a


def score(relative_frequency, top):
    return round(TOP + 30 * math.log10(relative_frequency / top))


def read_sentences(directory, split):
    """tokenized lower case sentences, split into parts at punctuation, numbers, links and user names"""
    texts = []
    for name in (f"smsa_{split}.tsv",):
        texts += [line.rsplit("\t", 1)[0] for line in open(directory / name, encoding="utf-8")]
    for name, column in ((f"emot_{split}.csv", "tweet"), (f"casa_{split}.csv", "sentence"), (f"hoasa_{split}.csv", "review")):
        texts += [row[column] for row in csv.DictReader(open(directory / name, encoding="utf-8"))]
    ud = {"train": "train", "valid": "dev", "test": "test"}[split]
    texts += [line[9:].strip() for line in open(directory / f"ud_{ud}.conllu", encoding="utf-8") if line.startswith("# text = ")]
    for text in texts:
        text = re.sub(r"https?\S+|[@#]\S+|\[\w+\]", " . ", text.lower())
        for part in re.split(r"[^a-z\s-]+", text):
            words = [word for word in part.split() if WORD.fullmatch(word)]
            if words:
                yield words


def get_unigrams(args):
    wordfreq = read_wordfreq(args.sources / "small_id.msgpack.gz")
    english = read_wordfreq(args.sources / "large_en.msgpack.gz")
    subtitles, total = read_subtitles(args.sources / "id_full.txt")
    top = max(wordfreq.values())

    def frequency(word):
        # subtitles alone contain too much of the language typical for movies, but they contain more words
        return 0.8 * wordfreq.get(word, 0) + 0.2 * subtitles.get(word, 0) / total

    lists = {name: read_words(name + ".txt") for name in ("proper", "acronyms", "loan", "offensive", "short", "extra", "ambiguous")}
    candidates = [w for w in set(wordfreq) | {w for w, c in subtitles.items() if c >= 3} if WORD.fullmatch(w)]
    valid = spell_check(candidates, args.hunspell)

    bases = valid | set(lists["extra"]) | set(lists["loan"]) | {line.split()[0] for line in read_list("slang.txt")}

    def is_derived(word):
        """derived from a valid word, but not a preposition that is wrongly attached to a word (e.g. dirumah)"""
        if word.startswith("di"):
            base = word[2:]
            if len(base) > 2 and any(p + base in valid or p + base[1:] in valid for p in ACTIVE):
                return True
            return len(base) > 5 and base.endswith("in") and base[:-2] in bases  # informal passive, e.g. dikirimin
        if word[0] in "mn" and "me" + word in valid:
            return True  # informal active, e.g. nolak or manggil
        if word.startswith("ke") and not word.endswith(("an", "nya")):
            return False
        return any(word.endswith(s) and len(word) - len(s) > 2 and word[:-len(s)] in bases for s in SUFFIXES) \
            or any(word.startswith(p) and len(word) - len(p) > 3 and word[len(p):] in valid for p in PREFIXES)

    unigrams = {}
    for word in candidates:
        f = frequency(word)
        if "-" in word and not is_reduplication(word):
            continue
        if word in valid:
            is_english = english.get(word, 0) > 3 * f and (f < 8e-6 or len(word) < 5)
            if len(word) < 4 or is_english or (word not in wordfreq and subtitles[word] < 5):
                continue
        elif english.get(word, 0) > 0.5 * f or len(word) < 5 or not is_derived(word):
            continue
        unigrams[word] = max(score(f, top), 30)
    for word in lists["short"] + lists["extra"] + lists["loan"]:
        f = min(frequency(word), 1e-4) if word in lists["loan"] else frequency(word)
        unigrams[word] = max(score(f, top) if f else 0, unigrams.get(word, 0), 75)
    for line in read_list("slang.txt"):
        word, value = line.split()
        unigrams[word] = int(value)
    both = set(lists["ambiguous"])  # words that are also used in lower case
    for word in lists["proper"] + lists["acronyms"]:
        if word.lower() not in both:
            unigrams.pop(word.lower(), None)
        f = frequency(word.lower())
        unigrams[word] = min(max(score(f, top) if f else 0, 75), 185) - (25 if word.lower() in both else 0)
    offensive = set(lists["offensive"])
    for word in offensive:
        unigrams.setdefault(word, max(score(frequency(word), top) if frequency(word) else 0, 60))
    offensive |= {w for w in unigrams if any(w.startswith(o) and w[len(o):] in ("nya", "mu", "ku", "lah") for o in offensive)}
    return unigrams, offensive


def get_bigrams(args, unigrams, offensive):
    cased = {word.lower(): word for word in sorted(unigrams, key=lambda w: unigrams[w])}
    first, pairs = collections.Counter(), collections.Counter()
    sentences = [(words, 1) for words in read_sentences(args.sources / "corpus", "train")]
    sentences += [(line.split(), 25) for line in read_list("phrases.txt")]
    for words, weight in sentences:
        first.update({word: weight * words.count(word) for word in set(words)})
        for a, b in zip(words, words[1:]):
            if a in cased and b in cased and cased[b] not in offensive:
                pairs[a, b] += weight
    result = collections.defaultdict(list)
    for (a, b), count in pairs.items():
        if count < 4:
            continue
        value = min(score((count - 1) / (first[a] + 20), 0.025), 250)
        if value > unigrams[cased[b]] + 5:
            result[cased[a]].append((value, cased[b]))
    return {word: sorted(following, reverse=True)[:16] for word, following in result.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sources", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    parser.add_argument("--version", type=int, default=1)
    parser.add_argument("--date", type=int, default=int(time.time()))
    args = parser.parse_args()
    args.hunspell = str(args.sources / "id_ID")
    unigrams, offensive = get_unigrams(args)
    bigrams = get_bigrams(args, unigrams, offensive)
    with open(args.output, "w", encoding="utf-8") as out:
        out.write(f"dictionary=main:id,locale=id,description=Indonesian (Tikta),date={args.date},version={args.version}\n")
        for word in sorted(unigrams, key=lambda w: (-unigrams[w], w)):
            flag = ",possibly_offensive=true" if word in offensive else ""
            out.write(f" word={word},f={unigrams[word]}{flag}\n")
            for value, following in bigrams.get(word, ()):
                out.write(f"  bigram={following},f={value}\n")
    print(f"{len(unigrams)} words, {sum(map(len, bigrams.values()))} word pairs")
    # words of sentences that were not used for creating the dictionary
    known = {word.lower() for word in unigrams}  # capitalization is not relevant here
    missing = collections.Counter()
    total = 0
    for words in read_sentences(args.sources / "corpus", "test"):
        total += len(words)
        missing.update(word for word in words if word not in known)
    print(f"{100 - 100 * sum(missing.values()) / total:.1f}% of {total} words in test sentences are known")
    print("missing:", " ".join(f"{w}:{c}" for w, c in missing.most_common(150)), file=sys.stderr)


if __name__ == "__main__":
    main()
