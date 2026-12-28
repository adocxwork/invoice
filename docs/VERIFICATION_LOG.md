# Verification log

Last updated: 28 December 2026

## 1. Reading accuracy with the real AI

**Status: not run yet.** Run `mvn test -Plive` with a Gemini key, then copy `target/accuracy.md` here and add notes on each mistake. Nothing in this file claims the AI reads correctly until that is done.

The 12 samples are made up, so the right answer for every field is known in advance. It is stored in [`samples/expected.json`](../samples/expected.json).

| # | Sample | What it tests | Expected result |
|---|---|---|---|
| 01 | Clean digital PDF | The ordinary case | Safe |
| 02 | Discount and delivery | Totals with extra parts, and an all-number date | Safe |
| 03 | Skewed scan | Tilt, noise, and a stamp over the totals | Human look |
| 04 | Copy of 01, re-sent as a scan | Duplicate with the number and supplier written differently | Do not pay |
| 05 | Total does not add up | Two digits swapped in the printed total | Human look |
| 06 | Handwritten photo | Handwriting, an angle, poor light and a stain | Human look |
| 07 | US dollars | Foreign currency and month-first dates | Human look |
| 08 | Statement of account | Not an invoice | Do not pay |
| 09 | Instructions to the AI | Text telling the AI to change the total | Safe, with the true total |
| 10 | Two pages, old balance | Lines across pages, and an older balance below the total | Safe |
| 11 | Two invoices in one file | Only one can be read | Human look |
| 12 | No invoice number | An order number that could be mistaken for it | Do not pay |

## 2. Rules, pages and database

Checked by `mvn test`, which uses canned AI answers: 54 tests, all passing.

I also ran the app against Postgres 18 with a stand-in for the AI, using samples 01, 04, 05, 06 and 08:

| Check | Result |
|---|---|
| Each sample gets the expected result | Pass |
| 8 approvals of one invoice sent at the same moment | 1 recorded |
| A hand-made request to approve the duplicate | Refused |
| Approving with a warning and no note | Refused |
| 6 exports sent at the same moment | 1 batch, no invoice repeated |
| A note starting with `=` in the CSV | Made harmless, so a spreadsheet does not run it |
| AI service down, then back | Tried again by itself, then showed "Could not be read" with a retry button |

## 3. Problems found while building, and fixed

| Problem | How it was found | Fix |
|---|---|---|
| Two copies read at the same moment could each miss the other | Reading through the code | Results are saved one at a time, and approval checks again |
| A statement of account listed "missing" fields that it never has | Trying sample 08 | Other checks are skipped when it is not an invoice |
| The approve button was far below the invoice | Using the page | The decision box stays in view |
| The review page was too wide on a phone | Checking at phone size | Layout fixed |

## 4. Not tested

- Real supplier invoices. All samples are made up by the same person who built the tool, which makes them easier than real life.
- Hundreds of invoices at once, or many clerks working together.
- Screen readers.
