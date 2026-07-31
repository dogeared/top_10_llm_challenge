-- Move the prize-claim window from the event onto each of its currencies.
--
-- An event can offer several currencies whose fulfilment deadlines differ, which one
-- event-level window can't express. The window is now a property of the currency; the
-- admin console seeds a new currency's window from the event's start/end dates, so the
-- common case (one shared window) still requires no extra input.
--
-- Backfill before dropping: every existing currency inherits the event window it was
-- being claimed under, so live events keep working across the deploy. Events with no
-- currency rows lose their window with nothing to carry it -- they could not be claimed
-- anyway (a claim resolves its window through the chosen currency).

ALTER TABLE event_currencies
    ADD COLUMN claim_start_date TIMESTAMPTZ,
    ADD COLUMN claim_end_date   TIMESTAMPTZ;

UPDATE event_currencies c
   SET claim_start_date = e.prize_claim_start_date,
       claim_end_date   = e.prize_claim_end_date
  FROM events e
 WHERE e.name = c.event_name;

ALTER TABLE events
    DROP COLUMN prize_claim_start_date,
    DROP COLUMN prize_claim_end_date;
