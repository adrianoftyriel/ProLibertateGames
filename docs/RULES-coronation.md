# Coronation

Five-suit rummy over eleven rounds, two to seven players. Lowest total wins.

## The pack

Two 58-card packs shuffled together: 116 cards. Five suits (stars ★, hearts ♥,
clubs ♣, spades ♠, diamonds ♦), each running 3 to King (there are no aces or
twos), and three jokers in each pack, six in all. Every card has its own id, so
two identical cards can always be told apart.

## Rounds

Round 1 deals 3 cards each, round 2 deals 4, and so on up to round 11, which
deals 13. In each round the rank equal to the number of cards dealt is wild
(threes in round 1 up to kings in round 11). Jokers are wild in every round.
The first discard is turned up and the rest is the stock. The dealer starts at
seat 0 and moves one seat on each round; the player after the dealer leads.

## A turn

1. **Draw** the top of the stock or take the top discard. An empty stock is
   refilled by shuffling the discards (all but the top card) back in.
2. **Discard** one card, or **go out**.

Going out means laying the *entire* remaining hand down in books and runs and
discarding one card. Nothing is laid down before then. Once somebody goes out
their round score is 0 and every other player gets exactly one final turn: draw
as usual, lay down any books and runs you can make, discard one card. Nobody
plays on anyone else's melds. Whatever is left in your hand counts against you.

## Melds

- A **book** is three or more cards of one rank, in any suits (with two packs
  a suit may repeat).
- A **run** is three or more consecutive cards of one suit between 3 and King,
  at most eleven long, with no repeated rank.
- Wilds stand in for anything, in any number, including next to each other.

## Scoring

Cards left in the hand count: 3 to 10 at face value, Jack 11, Queen 12, King 13;
the round's wild rank 20 (whatever its face value); a joker 50.

After round 11 the lowest total wins. With the tie-breaker option on, seats
sharing the lowest total play one more round of six cards with sixes wild, and
the points of that round are added.

## Called rounds

A table that cannot close does not play forever: after the stock has been
reshuffled eight times, or after forty laps of the table without anybody going
out, the round is called and every hand scores its best layout.
