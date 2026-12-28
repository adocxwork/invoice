# Questions and assumptions

## Questions for the council

Ordered by how much the answer would change the tool.

| # | Question | What I assumed instead | What would change |
|---|---|---|---|
| 1 | How was the invoice paid twice: the same file, a re-sent copy, or typed in twice? | Any of these. The same file is refused, and a re-sent copy is matched on supplier and invoice number. | If it was already in the payment system, we need that system's history too. |
| 2 | Which payment system do you use, and what can it import? | It accepts a CSV with one row per invoice. | The export format, or a direct connection. |
| 3 | What share of invoices are scans, photos or handwritten? | Mostly digital PDFs. | If most are scans, "always check scans" saves too little time and a second reading is needed first. |
| 4 | Who may approve, and above what amount is a second person needed? | Any clerk may approve. Over £5,000 always needs a human look. | Roles, sign-in and two-step approval. |
| 5 | May supplier invoices go to an outside AI service, and where must data be stored? | Only for this demo, with made-up invoices. | The AI service, the hosting region and the contract. |
| 6 | Do you pay without a purchase order? | Yes. Orders are not checked. | Matching to orders would become a main check. |
| 7 | Do you have an approved supplier list with bank details? | Not available to this tool. | Unknown suppliers and changed bank details could be flagged. |
| 8 | Which is worse: a wrong payment, or a clerk checking an invoice that was fine? | A wrong payment. | How strict each rule is. |
| 9 | How long must invoices and decisions be kept? | Nothing is deleted. | Automatic deletion. |

## Other assumptions

- **Country:** UK. Amounts are in GBP, and 03/04/2026 means 3 April. A foreign currency always needs a look.
- **Volume:** hundreds a week, so one small server is enough.
- **Approval is always a person's decision.** The tool never approves by itself.
- **Old invoices:** more than 365 days old needs a look, because it may already have been paid.
- **Rounding:** sums may differ by up to £0.02.
- **Same supplier, same total, within 14 days** is suspicious even when the invoice number differs. Monthly bills are further apart.
- **Credit notes** are handled elsewhere, so they are blocked here.
- **Edited values** are the clerk's responsibility. The old and new values are kept in the history.
