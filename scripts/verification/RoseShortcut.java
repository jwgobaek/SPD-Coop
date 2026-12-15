package com.shatteredpixel.shatteredpixeldungeon.lan;

import com.shatteredpixel.shatteredpixeldungeon.CoopSession;
import java.util.UUID;
import static org.junit.Assert.*;

/** A shortcut is a private preference bound to a persistent seat projection. */
public final class RoseShortcut {
    private final SeatProjection projection;
    private final SeatQuickslots layout;
    private final String reference;

    public RoseShortcut(CoopSession game, int seat, int sprite) {
        projection=new SeatProjection(UUID.randomUUID(),seat);
        projection.capture(game,1,"IN_GAME",null,null);
        var before=new PublicDungeon(projection.current);
        var item=before.belongings.stream().filter(i->i.sprite==sprite).findFirst().orElseThrow();
        assertFalse(before.source.rows.containsKey("scrollgear"+item.id));
        reference=item.reference;
        layout=SeatQuickslots.empty().bind(2,item);
    }

    public void unchanged(CoopSession game, int seat) throws Exception {
        projection.capture(game,2,"IN_GAME",null,null);
        var current=new PublicDungeon(projection.current);
        assertEquals(reference,layout.reconnectItems(current).item(2,current).reference);
        assertNull(layout.item(2,ProjectionChecks.decodedSeat(game,1-seat)));
    }
}
