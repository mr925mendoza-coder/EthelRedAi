# FLAT_FILE_SCHEMA.md — Ethel Red AI's flat-file books

Her knowledge lives in plain flat files inside the Shadow's
workspace (`filesDir/shadow/`). No database engine, ever: every
book is human-auditable, diff-able, and — since v44 — packed
verbatim into the memory bundle. This document is the formal
schema discipline the code comments refer to.

## §1 learned_library.tsv

Tab-separated, one learned word per line, six fields:

| # | field | notes |
|---|-------|-------|
| 1 | word | the learned key, lowercase |
| 2 | pos | part of speech, or empty |
| 3 | category | `web.learned` / `gemini.learned` for learned rows |
| 4 | definition | the gloss, one line |
| 5 | synonyms | comma-separated, may be empty |
| 6 | source | `<tag> <yyyy-MM-dd>` — tag is `web_learned` (local guarded fetch), `gemini_lookup` (Teach, v43), or another dated provenance |

The bundled dictionary definition always stays primary; learned
rows merge on top at load (LearnedLibrary).

## §2 projects/index.jsonl

One JSON object per shelved build (ProjectShelf): slug, kind,
title, height/width, measured share, scad/stl paths, timestamp.
The per-slug files live in `projects/<slug>/`.

## §3 library_models/index.jsonl

One JSON object per curation record (LibraryModels): slug,
status (`reference` / `superseded`), triangle count re-counted
from the file, `humanVerified` (bool), `verifiedBy` ("Mar" or
""), `provenance` (`mar` / `gemini`), `generatedBy`, date. The
per-slug model files live in `library_models/<slug>/`.

## §4 The memory bundle (v44) — MANIFEST.json

`ethel_memory_bundle.zip` (filesDir/backup/, uploaded to
Firebase Cloud Storage and Google Drive) contains exactly the
book set — `learned_library.tsv`, `run_recipes.jsonl`,
`library_models/**`, `projects/**` — plus a first entry,
`MANIFEST.json`:

```json
{
  "format": "ethel-memory-bundle/1",
  "packedAt": <epoch millis>,
  "counts": {"learnedRows": n, "recipes": n, "modelRecords": n,
             "shelfRecords": n, "files": n},
  "entries": [{"path": "…", "size": n, "sha256": "…"}, …]
}
```

Scratch (`sandbox_work/`, runtime extractions, renders) is
never in the set. Restore verifies every entry's size + SHA-256
against the manifest before anything lands, and lands ONLY
into an empty book.

## §5 run_recipes.jsonl (v44) — the work van's logbook

One JSON object per escorted Gemini run (RunRecipes), appended
by the :shadow doll on the escort gateway's delivery:

| field | type | rule |
|-------|------|------|
| `ts` | number | epoch millis of the run |
| `intent` | string | one of: `egm_dispatch`, `egm_talk`, `teach_lookup`, `vision_look`, `bridge_ask`, `map_ask`, `superviz_turn` |
| `inputs` | string | the run's key inputs, REDACTED then trimmed to ≤ 200 chars (see below) |
| `steps` | string[] | ≤ 8 steps, each ≤ 80 chars, scrubbed the same way |
| `outcome` | string | `answered` or `fell` — falls are recorded AS falls |
| `reason` | string | why it fell (trimmed, scrubbed); empty when answered |
| `pointer` | string | what the run produced: `learned:<word>`, a model slug, or empty |
| `provenance` | string | `gemini` for every escorted run |
| `hash` | string | SHA-256 of `intent + "\n" + inputs` — the dedup key; a hash already in the book is not written twice |

REDACTION LAW: before any field is written, credential-shaped
material is scrubbed — Google API keys (`AIza…`), `Bearer …`
tokens, `key=` query values, and any value after an
api-key/token/password/secret/authorization label becomes
`[redacted]`. Full payloads are never recorded: no image bytes,
no request bodies — inputs are a trim, never the run itself.
Recipe writing never blocks or can crash the run it rides on.
