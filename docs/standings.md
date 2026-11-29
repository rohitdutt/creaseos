# Match lock, results and standings

`POST /api/v1/matches/{id}/lock` (match referee or an administrator of the host org) turns a COMPLETED match into LOCKED: it computes the result from the stored scorecard, writes one `match_team_stats` row per team, and sets winner, summary and points on the match. `{"noResult":true,"reason":"rain"}` locks an abandoned match with the `no_result` points. A locked match takes no more scoring. Standings count locked matches only.

## Limited overs
- More runs wins. Chasing side: "won by N wickets" (players per side - 1 - wickets lost). Batting first: "won by N runs". Equal runs: tie.
- Points from the tournament `points_rules`: win, tie, loss, no_result.
- NRR = runs scored / overs faced - runs conceded / overs bowled, 4 decimals. An all-out innings counts the full quota of overs. No-result matches add no runs or overs.
- Rank: points, then wins, then NRR.

## Multi-day (rules to confirm with the association)
- Outright result when the last innings is finished (all out or declared) or the target is passed; "by an innings and N runs" after 3 innings. Otherwise a draw.
- Points: outright win `outright_win`, loser `loss`, tie `tie` each. In a draw the first-innings leader gets `innings_lead` and the other side `no_result`.
- `bonus_point` is stored in the rules but not awarded yet: the bonus conditions are not defined.
- Quotient = (runs per wicket for) / (runs per wicket against); rank: points, wins, quotient.

`GET /api/v1/public/tournaments/{id}/standings` is public and grouped by group name.
