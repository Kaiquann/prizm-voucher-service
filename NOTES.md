# NOTES

## What I changed and why
- **Per-user redemption limit (default 2).**
  - Added a `max_redemptions_per_user` column to `campaign`.
  - Redeem rejects once a user reaches the limit, and voided redemptions count.
  - A rejected request changes nothing. The API and void behaviour are unchanged.
- **Redeem is safe under concurrent requests.**
  - Redeem now runs in one transaction and locks the voucher row, then the campaign row.
  - The audit call now runs after commit, so it never holds the locks.
  - Before this, parallel requests could redeem one voucher 20 times, exceed the limit, and oversell stock.
- **Tests.**
  - New tests cover the limit, the "nothing changes on reject" case, and concurrency.
  - Each was checked against deliberately broken code to make sure it catches the bug.

## What I noticed but did not change
- The audit API key is hardcoded and in git history. It needs rotating.
- The audit call has no timeouts, and failed events are lost.
- Void has no state checks and never returns stock.
- Stats count voided vouchers as redeemed.
- There are no unique constraints on `voucher.code` or `redemption.voucher_id`.
- The seed data stock numbers don't match the vouchers.
- Failures return HTTP 200 with `"FAILED"`. I kept this because the storefront depends on it.

## What I'd do next
1. Rotate the API key and move it to config.
2. Add audit timeouts and retries.
3. Add DB constraints and an index on `redemption(campaign_id, user_id)`.
4. Load-test the locking on the real database.
5. Agree void rules with product, then fix void and stats.

## Reflection
- **What I got wrong first:**
  - I forgot to give the AI the task at the start, so it planned to fix everything.
  - 3 tests failed because my terminal was on Java 25. The build needs a JDK between 17 and 21.
- **AI suggestion I rejected:** The first big plan. It was too much for one feature in 3–4 hours.
- **What took longest:** Setting up Java 21 and GitHub.
