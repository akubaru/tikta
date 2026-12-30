# Indonesian dictionary

`build.py` creates the word list for `dictionaries/main_id.dict` from open word frequency data and the lists in this folder.

## Files

| File | Content |
|---|---|
| `slang.txt` | informal words and abbreviations with their score (0-255) |
| `extra.txt`, `loan.txt`, `short.txt` | common words missing in the spelling dictionary, loanwords, and all allowed words with up to 3 letters |
| `proper.txt`, `acronyms.txt` | names and acronyms, written with capital letters |
| `ambiguous.txt` | names and acronyms that are also normal words |
| `offensive.txt` | words that are only suggested if offensive words are not blocked |
| `phrases.txt` | everyday phrases, used for next word suggestions |

Missing or wrong word? Please open an issue, or change the matching list.

## Usage

Needs Python with `msgpack`, and the `hunspell` command. Put these files into one folder:

- `small_id.msgpack.gz` and `large_en.msgpack.gz` from the [wordfreq](https://pypi.org/project/wordfreq/) 3.1.1 package
- `id_full.txt` from [FrequencyWords](https://github.com/hermitdave/FrequencyWords/tree/master/content/2018/id)
- `id_ID.aff` and `id_ID.dic` from [LibreOffice dictionaries](https://github.com/LibreOffice/dictionaries/tree/master/id)
- `corpus/` with the sentences from [IndoNLU](https://github.com/IndoNLP/indonlu) (smsa, emot, casa, hoasa) and [UD Indonesian-GSD](https://github.com/UniversalDependencies/UD_Indonesian-GSD) (`ud_train.conllu`, `ud_dev.conllu`, `ud_test.conllu`)

```
python3 build.py <folder> main_id.combined
TIKTA_DICT_SOURCE=$PWD/main_id.combined ../../gradlew -p ../.. testRunTestsUnitTest --tests '*IndonesianDictionaryTest'
```

The second command writes `dictionaries/main_id.dict`. The first one also shows how many words of the test sentences are known. Their word pairs are not used, but some words from them were added to the lists.

## Sources and license

The dictionary (`dictionaries/main_id.dict`) is available under [CC BY-SA 4.0](../../LICENSE-CC-BY-SA-4.0). It contains data derived from:

- [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer, data under CC BY-SA 4.0
- [FrequencyWords](https://github.com/hermitdave/FrequencyWords) by Hermit Dave, CC BY-SA 4.0, based on [OpenSubtitles](https://www.opensubtitles.org/) via [OPUS](https://opus.nlpl.eu/)
- [UD Indonesian-GSD](https://github.com/UniversalDependencies/UD_Indonesian-GSD), CC BY-SA 4.0
- [IndoNLU](https://github.com/IndoNLP/indonlu), Apache-2.0: only counts of words that are next to each other

The Indonesian spelling dictionary from LibreOffice (LGPL-3.0) is only used to check which words are valid, and is not included. The word frequencies were changed: they are combined, filtered and converted to scores.
