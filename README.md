# AI invoice reader for a city council: Aditya Gupta

Invoice Check reads a supplier invoice with AI, then uses plain rules to tell a clerk whether it is **safe to approve**, **needs a human look** or **should not be paid**.

- [Questions and assumptions](docs/QUESTIONS_AND_ASSUMPTIONS.md)
- [Verification log](docs/VERIFICATION_LOG.md)

![The list of invoices, each marked safe to approve, needs a human look, or do not pay](docs/images/queue.png)

## The problem, in my words

Retyping is slow, but the costly part is trust. An AI that reads 95% of invoices correctly does not help if the clerk cannot tell which 5% are wrong, because they would have to check them all.

So the tool has two jobs: copy the data, and show which copies can be relied on. It must also remember past invoices, because one was paid twice last month.

## Questions I asked (and the answers), and questions I'd still ask

I have no answers from the council, so nothing below is presented as one. These are the questions I'd still ask, and what I assumed so the work could go on:

1. **How was the invoice paid twice: the same file, a re-sent copy, or typed in twice?** I assumed any of these, so the tool refuses the same file and matches re-sent copies by supplier and invoice number.
2. **Which payment system do you use, and what can it import?** I assumed a CSV file with one row per invoice.
3. **How many invoices are scans, photos or handwritten?** I assumed most are digital PDFs. If most are scans, sending every scan to a person saves too little time.
4. **Who may approve, and when is a second person needed?** I assumed any clerk may, and that anything over £5,000 needs a closer look.
5. **May invoices go to an outside AI service?** I assumed not yet, so this demo is for made-up invoices only.

Four more questions, and what each answer would change, are in [Questions and assumptions](docs/QUESTIONS_AND_ASSUMPTIONS.md).

## Assumptions I made

- A clerk always makes the final decision. "Safe" means every check passed, not that payment is automatic.
- The council is in the UK: pounds, and dates written day first.
- Anything over £5,000 always needs a person.
- The payment system can import a CSV file.

Each of these is a setting in `application.properties` or is explained in the assumptions note.

## What I built and how to run it

You need Java 21, Maven and a free [Gemini API key](https://aistudio.google.com/apikey).

```bash
cp .env.example .env    # then put your key in .env
mvn spring-boot:run     # http://localhost:8080
```

No database setup is needed locally: it uses an H2 file in `data/`. Try the files in [`samples/`](samples), in number order.

**What a clerk does**

1. Uploads one or more PDFs, JPEGs or PNGs. They are read in the background.
2. Opens an invoice and sees the original beside the extracted fields, with the reasons for the result at the top.
3. Corrects anything wrong. Every check runs again.
4. Approves or rejects. Approving an invoice with warnings needs a note saying what was checked.
5. Exports approved invoices as CSV instead of retyping them. Each invoice is exported once.

**How the result is decided**

```
file → Gemini copies the fields → Java checks them → result → clerk decides → CSV
```

The AI never decides. Its answer is treated as unproven, and these rules judge it:

| Check | Result if it fails |
|---|---|
| Same supplier and invoice number seen before, even if written differently | Do not pay |
| Not an invoice (a statement or quote, for example) | Do not pay |
| Supplier, number, date or total is missing | Do not pay until corrected |
| Quantity × price, line items and totals add up | Human look |
| Supplier, number, date and total appear in the PDF's own text | Human look |
| Our own reading of the printed date matches the AI's | Human look |
| Scan or photo, foreign currency, over the limit, old or future date, or a field the AI found unclear | Human look |

![A re-sent copy blocked as a duplicate, although its number and supplier name are written differently](docs/images/duplicate.png)

**Design choices**

- **Rules instead of an AI confidence score.** A model can be confidently wrong. "The parts add up to 1,497.60, but the total says 1,947.60" is something a clerk can check.
- **Digital PDFs are checked against their own text.** That text does not come from the AI, so a match is independent evidence.
- **Scans are never marked safe.** They have no such text. This costs clerk time, and I chose that over a false "safe".
- **Duplicates are stopped twice.** The rules warn the clerk, and a unique column in the database refuses a second approval even if two clerks click together.
- **A second AI model as backup.** In testing, the newest Gemini models were often overloaded. If the first model is busy, the next try goes to the second, and the history shows which one read the invoice.
- **Spring Boot with server-rendered pages.** It is one application to run and deploy, with little JavaScript.

**Deploying (Render and Neon, both free)**

There is no live link: the demo is a video. The deployment files are included, but I have not tested them.

1. Create a Neon project and copy its host, database, user and password.
2. In Render, choose New > Blueprint and pick this repository. It reads `render.yaml`.
3. Fill in `GEMINI_API_KEY`, `DATABASE_URL` (`jdbc:postgresql://HOST/DATABASE?sslmode=require`), `DATABASE_USERNAME` and `DATABASE_PASSWORD`.

Tables are created on first start. A free Render server sleeps when idle, so the first visit can be slow.

**Known limits**

- **No login.** The clerk types their name, so the history is not proof of who acted. A real deployment needs the council's sign-in.
- **Not for real invoices yet.** Google may use free-tier content to improve its products. A real deployment needs a paid tier and a data agreement.
- **The free tier is too small for real use.** The main model allowed 5 reads a minute and 20 a day when I tested. After that, the less accurate backup model does the reading. 12 invoices took about a minute.
- **"Safe" means the reading is consistent, not that the bill is genuine.** It does not check purchase orders, delivery or changed bank details.
- **The PDF text check proves a number is on the page, not that it is in the right place.** The sums usually catch a mix-up, but not always.
- **A supplier who reuses invoice numbers each year** will be blocked as a duplicate, and there is no supervisor override.
- **Only the first invoice is read** when a file holds several. The clerk is told to split it.

## How I checked it works

- `mvn test` runs automated tests of the rules, the Gemini connection (with canned replies) and the whole journey from upload to export.
- `mvn test -Plive` sends 12 sample invoices to the real AI and compares every field with [`samples/expected.json`](samples/expected.json). It fails if a wrong reading is ever marked safe.

| Real AI, 12 samples | Main model | Backup model |
|---|---|---|
| Fields read correctly | 100 of 101 | 98 of 101 |
| Correct result shown | 12 of 12 | 11 of 12 |
| Wrong readings marked safe | 0 | 0 |

The backup's one wrong result was a good invoice sent for a human look. A later run, read entirely by the backup, got 97 of 101 fields right and still marked nothing wrong as safe. These samples are made up and few, so this does not predict accuracy on real invoices.

Results, including what went wrong, are in the [verification log](docs/VERIFICATION_LOG.md).

## How I used AI tools

- **My part:** I chose the stack, the AI service and the hosting plan, and ran the finished tool myself from upload to export, as the demo shows.
- **As a coding agent:** I worked with Claude Code on the code, tests, sample invoices and documents.
- **In the product:** Google Gemini reads the documents. It has no say in the result.
- **Checking the AI's work:** AI-written code can look right and be wrong, so it had to pass automated tests, and sample invoices whose right answers were fixed before the AI read them. The mistakes this found are in the verification log.

## What I'd do next with more time

1. Test on a few hundred of the council's real, already-paid invoices and measure how often "safe" is wrong.
2. Add the council's sign-in, and a second approver for large amounts.
3. Match against purchase orders and the supplier list, and warn when bank details change.
4. Read scans a second time with a different method, so good scans can earn "safe".

## Demo: [4-minute video](https://drive.google.com/file/d/17Mpuhtx_ImFMjXm0gxcaOse_GynjB_Fe/view?usp=sharing)

| Time | What happens |
|---|---|
| 0:42 | A clean invoice is uploaded and comes back **safe to approve**, with its passed checks, history and structured data |
| 1:21 | A re-sent copy of it is marked **do not pay**, with no approve button |
| 1:48 | An invoice whose total does not add up **needs a human look**, with the reason |
| 2:24 | So does a handwritten photo |
| 2:48 | The copy is rejected with a note |
| 3:03 | The first invoice is approved |
| 3:15 | The approved invoice is exported and the CSV file is opened |
