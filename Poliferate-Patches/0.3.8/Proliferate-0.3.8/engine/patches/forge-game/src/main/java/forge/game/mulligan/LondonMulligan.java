package forge.game.mulligan;

import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

public class LondonMulligan extends AbstractMulligan {
    public LondonMulligan(Player p, boolean firstMullFree) {
        super(p, firstMullFree);
    }

    @Override
    public boolean canMulligan() {
        return !kept && tuckCardsDuringMulligan() <= player.getMaxHandSize();
    }

    @Override
    public int handSizeAfterNextMulligan() {
        return player.getMaxHandSize();
    }

    @Override
    public void mulliganDraw() {
        player.drawCards(handSizeAfterNextMulligan());
        int tuckingCards = tuckCardsDuringMulligan();
        CardCollection hand = new CardCollection(player.getCardsIn(ZoneType.Hand));

        toBottom(player.getController().tuckCardsViaMulligan(hand, tuckingCards));
    }

    private void toBottom(CardCollectionView cards) {
        for (final Card c : cards) {
            player.getGame().getAction().moveToLibrary(c, -1, null);
        }
    }

    /** Proliferate (MulliganService.Table): mulligan() in two steps. This one ends with the new hand; false = there was none to shuffle away. */
    public boolean newHand() {
        if (!shuffleHandAway()) return false;
        player.drawCards(handSizeAfterNextMulligan());
        return true;
    }

    /** ... and this one, once the player has picked tuckCardsDuringMulligan() cards for the bottom. */
    public void putBack(CardCollectionView cards) {
        toBottom(cards);
        player.onMulliganned();
    }

    @Override
    public int tuckCardsDuringMulligan() {
        if (timesMulliganed == 0) {
            return 0;
        }

        int extraCard = firstMulliganFree ? 1 : 0;
        return timesMulliganed - extraCard;
    }
}
