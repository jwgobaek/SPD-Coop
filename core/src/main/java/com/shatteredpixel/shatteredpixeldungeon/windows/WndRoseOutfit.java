package com.shatteredpixel.shatteredpixeldungeon.windows;

import com.shatteredpixel.shatteredpixeldungeon.lan.PublicDungeon;
import com.shatteredpixel.shatteredpixeldungeon.messages.Messages;
import com.shatteredpixel.shatteredpixeldungeon.scenes.CoopScene;
import com.shatteredpixel.shatteredpixeldungeon.scenes.PixelScene;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSprite;
import com.shatteredpixel.shatteredpixeldungeon.sprites.ItemSpriteSheet;
import com.shatteredpixel.shatteredpixeldungeon.ui.ItemButton;
import com.shatteredpixel.shatteredpixeldungeon.ui.RenderedTextBlock;
import com.shatteredpixel.shatteredpixeldungeon.ui.Window;

/** Original ghost-equipment layout backed by the wearer's private inventory projection. */
public class WndRoseOutfit extends Window {
    public WndRoseOutfit(CoopScene scene, PublicDungeon view, PublicDungeon.Loot rose) {
        int width = 116;
        String[] slots = view.source.rows.get("roseoutfit"+rose.id).split(",");
        IconTitle title = new IconTitle();
        title.icon(new ItemSprite(rose.sprite));
        title.label(Messages.get("items.artifacts.driedrose$wndghosthero.title"));
        title.setRect(0,0,width,0);
        add(title);
        RenderedTextBlock info = PixelScene.renderTextBlock(
                Messages.get("items.artifacts.driedrose$wndghosthero.desc", Integer.parseInt(slots[0])),6);
        info.maxWidth(width);
        info.setPos(0,title.bottom()+2);
        add(info);
        for (int i=0; i<2; i++) {
            boolean weapon = i == 0;
            int sprite = Integer.parseInt(slots[i+1]);
            String action = (sprite < 0 ? "ROSE_" : "ROSE_RETURN_") + (weapon ? "WEAPON" : "ARMOR");
            ItemButton slot = new ItemButton() {
                @Override protected void onClick() {
                    hide();
                    scene.useItem(view,rose,action);
                }
            };
            slot.item(new WndBag.Placeholder(sprite >= 0 ? sprite :
                    weapon ? ItemSpriteSheet.WEAPON_HOLDER : ItemSpriteSheet.ARMOR_HOLDER));
            slot.setRect(20+44*i,info.bottom()+2,32,32);
            add(slot);
        }
        resize(width,(int)Math.ceil(info.bottom()+34));
    }
}
