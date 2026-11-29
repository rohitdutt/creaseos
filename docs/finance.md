# Finance

Amounts are BIGINT paise. Each association (organization) has its own ledger, its own settings and, in live mode, its own Razorpay account.

## Ledger (append-only double entry)
`ledger_journals` + `ledger_entries` are insert-only. `LedgerService` is the only writer: a journal must balance, is posted once per idempotency key, and is corrected only by a reversing journal. Production DB users should not hold UPDATE/DELETE on the `ledger_*` tables. `transactions` is the payment record (its status moves); the ledger is the evidence.

| Event | Posting |
|---|---|
| Payment captured | Dr Razorpay clearing (total) / Cr income (base) / Cr GST payable |
| Settlement | Dr Bank (gross - fee) / Dr Gateway fee / Cr Razorpay clearing (gross) |
| Refund | exact mirror of the capture journal |
| Honorarium accrued | Dr Honorarium expense (gross) / Cr Honorarium payable (net) / Cr TDS payable |
| Honorarium paid | Dr Honorarium payable (net) / Cr Bank |

## Payments
- `POST /finance/orders` with an `Idempotency-Key` header. Fees come from `PUT /finance/fees` (per association, optionally per tournament); only donations and sponsorships take an amount from the payer.
- GST per association (`PUT /finance/settings/{orgId}`): rate in basis points, exclusive or inclusive. Donations carry no GST. Default rate 0 until set.
- `POST /webhooks/razorpay`: HMAC-SHA256 against the secret of the association that owns the order; bad signature 401; replays and unknown orders return 200 and post nothing; a captured amount different from the order amount is not posted.
- Refunds are issued in the Razorpay dashboard; `POST /finance/transactions/{id}/refund` (or the `refund.processed` webhook) records the reversal. The API does not move money.
- `app.razorpay.mode=mock` (default) never calls Razorpay. `live` needs `app.razorpay.accounts.<orgId>.*` or `default-account.*` (key id, key secret, webhook secret) from the environment. The live Orders call has not been run against Razorpay.

## Honorariums
Rates are per tournament (`PUT /tournaments/{id}/honorarium-rates`, roles SCORER, UMPIRE, MATCH_REFEREE). `POST /finance/honorariums/calculate/{matchId}` runs on a LOCKED match, once per official (safe to repeat). TDS: once a payee's honorariums from the association pass the threshold in the financial year (April to March, IST), TDS is deducted on everything above what was already taxed, at the PAN rate, or the higher no-PAN rate (PAN from `PUT /finance/tax-profile`). Defaults (10%, 20%, Rs 30,000) are placeholders: set them with your accountant. TDS remittance to the government and GST returns are not modelled.

## Reports
`GET /finance/ledger/balances?orgId=` (trial balance) and `GET /finance/ledger/export.csv?orgId=&from=&to=` (cells starting with = + - @ are neutralised).
