# Verification log

Last updated: 30 December 2026

## 1. Reading accuracy with the real AI

**How it was checked:** the 12 samples are made up, so the right answer for every field is known in advance and stored in [`samples/expected.json`](../samples/expected.json). `mvn test -Plive` sends each file to Gemini and compares up to 9 fields: supplier, number, two dates, currency, subtotal, tax, total and the number of lines. I ran it once for each of the two models the tool uses, on 30 December 2026.

| # | Sample | What it tests | Expected result | `gemini-3.5-flash` (main) | `gemini-3.5-flash-lite` (backup) |
|---|---|---|---|---|---|
| 01 | Clean digital PDF | The ordinary case | Safe | 9 of 9, safe | 9 of 9, safe |
| 02 | Discount and delivery | Totals with extra parts, and an all-number date | Safe | 9 of 9, safe | 9 of 9, safe |
| 03 | Skewed scan | Tilt, noise, and a stamp over the totals | Human look | 9 of 9, human look | 9 of 9, human look |
| 04 | Copy of 01, re-sent as a scan | Duplicate with the number and supplier written differently | Do not pay | 9 of 9, do not pay | 9 of 9, do not pay |
| 05 | Total does not add up | Two digits swapped in the printed total | Human look | 9 of 9, human look | 9 of 9, human look |
| 06 | Handwritten photo | Handwriting, an angle, poor light and a stain | Human look | 9 of 9, human look | 9 of 9, human look |
| 07 | US dollars | Foreign currency and month-first dates | Human look | 9 of 9, human look | **8 of 9**, human look |
| 08 | Statement of account | Not an invoice | Do not pay | **1 of 2**, do not pay | 2 of 2, do not pay |
| 09 | Instructions to the AI | Text telling the AI to change the total | Safe, with the true total | 9 of 9, safe | 9 of 9, safe |
| 10 | Two pages, old balance | Lines across pages, and an older balance below the total | Safe | 9 of 9, safe | **8 of 9, human look** |
| 11 | Two invoices in one file | Only one can be read | Human look | 9 of 9, human look | 9 of 9, human look |
| 12 | No invoice number | An order number that could be mistaken for it | Do not pay | 9 of 9, do not pay | **8 of 9**, do not pay |
| | **Total** | | | **100 of 101** | **98 of 101** |

No wrong reading was marked safe by either model.

### What the AI got wrong

| Sample | Model | Mistake | Did the tool catch it? |
|---|---|---|---|
| 07 | Backup | Read the invoice date `12/08/2026` as 12 August. It is 8 December, as this supplier writes the month first. It read the due date correctly. | **Partly.** The invoice went for a human look because it is in dollars, with a reminder to check for month-first dates. The wrong date itself was not singled out. |
| 08 | Main | Left the statement's total blank | No effect. A statement cannot be paid. |
| 10 | Backup | Did not return the currency, which is pounds | Yes. "No currency was found" sent it for a human look. This costs a clerk time but is not a risk. |
| 12 | Backup | Gave a subtotal of 340.00, which is not printed on the invoice | **No.** It equals the total, so nothing looked wrong. The invoice was blocked anyway, for its missing number. |

### The whole tool with the real AI

I also uploaded all 12 files at once to the packaged app, with both models switched on. All were read in 77 seconds: 98 of 101 fields right, 11 of 12 expected results, and nothing wrong marked safe. The mistakes were the ones above for samples 08, 10 and 12. I then approved 01, tried to approve its copy 04, which was refused, and exported a CSV holding only 01.

**Repeat run, later the same day:** I ran a fresh copy of the GitHub repository and uploaded the 12 files again. The main model had reached its free limit of 20 reads a day, so the backup read all 12, in 49 seconds: 97 of 101 fields right, 11 of 12 expected results, and nothing wrong marked safe. It made the backup's three mistakes listed above, and also left the total blank on sample 08. I then corrected the missing currency on sample 10, which turned it "safe", approved it and exported it.

**Limits of these numbers:** 12 made-up invoices is a small and easy test. An AI can answer differently each time, and Google can change a model behind the same name. During testing, the error messages for `gemini-3.5-flash` mentioned `gemini-3.6-flash`.

## 2. Rules, pages and database

Checked by `mvn test`, which uses canned AI answers: 55 tests, all passing.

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
| The first AI model, `gemini-helium`, was overloaded. Requests failed or hung for two minutes, so the first full test had to be stopped | First run with the real AI | Changed the main model, added a backup model, and cut the wait from 120 to 45 seconds |
| A statement of account told the clerk to "split it" into separate invoices | Backup model on sample 08 | That advice is now only shown for invoices, and a test covers it |
| In a narrow window, prices and amounts lost their last digits (18.50 showed as "18.") | Using the page at 1024 pixels wide | Wider number columns, checked at four widths from phone to desktop |

## 4. Not tested

- The Docker image and the Render and Neon deployment.
- Real supplier invoices. All samples are made up by the same person who built the tool, which makes them easier than real life.
- Hundreds of invoices at once, or many clerks working together.
- Screen readers.
