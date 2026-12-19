"""Build test-only overlays for the regular inventory and personal discovery drivers."""
import sys
from pathlib import Path


def prepare(t, u, d):
    def patch(source, edits):
        code = source.read_text()
        for anchor, replacement in edits:
            if code.count(anchor) != 1:
                raise ValueError(anchor)
            code = code.replace(anchor, replacement.replace('@original', anchor))
        (d / source.name).write_text(code)

    patch(t/'PlayerGrowthTest.java', [
        ('public static StagedInput stage(CoopSession g,String stage) {', '''@original
        String insight=System.getProperty("insight.scenario");
        if (insight!=null && stage.startsWith("prisonitemembercall"))
            return InsightFixture.stage(g,stage.endsWith("1")?1:0,insight);
        if (insight!=null && stage.startsWith("trinityspirithistory"))
            return InsightFixture.stage(g,stage.endsWith("1")?1:0,"select-"+insight);
        ''')])
    patch(t/'SealArtsTest.java', [
        ('public static void prepareSelectors(CoopSession game, String kind, int seats) {', '''@original
        String insight=System.getProperty("insight.scenario");
        if(insight!=null) {
            InsightFixture.stage(game,0,"select-"+insight);
            return;
        }
        ''')])
    patch(u/'CoopRenderSmoke.java', [
        ('private static Selector selectorCase() {','''@original
        String insight=System.getProperty("insight.scenario");
        if(insight!=null) return InsightFixture.mind(insight)?Selector.MIND:Selector.SPIRIT;'''),
        ('String expected=System.getProperty("spd.selector.spirit");',
         'String expected=System.getProperty("insight.scenario",System.getProperty("spd.selector.spirit"));'),
        ('if (selector==Selector.BODY && System.getProperty("spd.selector.glyph")!=null) {',
         'if (System.getProperty("insight.scenario")!=null || selector==Selector.BODY && System.getProperty("spd.selector.glyph")!=null) {'),
        ('shot("armor-choice");\n                click(button);','''@original
                if(selector==Selector.MIND || frame().dungeon.source.rows.containsKey("aimspirit")) {
                    waitForButton("cancel");
                    var now=frame().dungeon;
                    press(mapPoint(now,InsightFixture.cell(now,"cast-"+memory.name())));
                }'''),
        ('shot("armor-applied");','''if (System.getProperty("insight.scenario")!=null)
                    InsightFixture.result(frame().dungeon,"cast-"+memory.name());
                @original'''),
        ('private static void exerciseFieldSpell() throws Exception {','''
    private static void selectSource(PublicDungeon.Loot item,String action) throws Exception {
        click("bag");
        await(CoopRenderSmoke::selectorOpen);
        if(item.bagIndex>0) openInventoryTab(item.bagIndex);
        press(inventoryPoint(item.id));
        click(action.toLowerCase(java.util.Locale.ROOT));
    }

    @original
        String op=System.getProperty("insight.scenario");
        if(op!=null) {
            // The initial turn offer can precede the staged inventory image.
            // Use a single frame per poll. Keep the existing deadline and action checks.
            var early=frame();
            if (early.dungeon!=null && early.dungeon.offered
                    && early.dungeon.belongings.stream().noneMatch(i->InsightFixture.source(early.dungeon,i,op)))
                System.out.println("INVENTORY_PENDING "+op+" version="+early.image.version);
            await(()->{
                var snap=frame().dungeon;
                return snap!=null && snap.offered
                        && snap.belongings.stream().anyMatch(i->InsightFixture.source(snap,i,op));
            });
            var initial=frame().dungeon;
            if((op.equals("leather") || InsightFixture.heavy(op)) && initial.heroClass.equals("WARRIOR")) {
                // Keep the attached seal on the old armor, as required by the game.
                var worn=initial.belongings.stream().filter(i->i.slot.equals("ARMOR")).findFirst().orElseThrow();
                mapPoint(initial,initial.pos);
                selectSource(worn,"UNEQUIP");
                await(()->frame().image.version>initial.source.version && frame().dungeon.offered
                        && frame().pending==0 && "APPLIED".equals(frame().lastResult));
                System.out.println("PASS explicit seal armor removal");
            }
            var snap=frame().dungeon;
            var source=snap.belongings.stream().filter(i->InsightFixture.source(snap,i,op)).findFirst().orElseThrow();
            var target=InsightFixture.target(snap,op);
            String verb=InsightFixture.verb(op);
            long prior=frame().lastAction;
            mapPoint(snap,snap.pos);
            shot("ready");
            selectSource(source,verb);
            if(verb.equals("THROW")) press(mapPoint(snap,InsightFixture.cell(snap,op)));
            if(target!=null) {
                await(CoopRenderSmoke::selectorOpen);
                shot("target");
                Robot keyboard=new Robot();
                keyboard.keyPress(java.awt.event.KeyEvent.VK_ESCAPE);
                keyboard.keyRelease(java.awt.event.KeyEvent.VK_ESCAPE);
                await(()->!selectorOpen());
                if(frame().image!=snap.source || frame().lastAction!=prior) throw new AssertionError("cancel");
                selectSource(source,verb);
                await(CoopRenderSmoke::selectorOpen);
                if(target.bagIndex>0) openInventoryTab(target.bagIndex);
                press(inventoryPoint(target.id));
            }
            await(()->frame().lastAction>prior && frame().image.version>snap.source.version && frame().pending==0
                    && "APPLIED".equals(frame().lastResult));
            InsightFixture.result(frame().dungeon,op);
            shot("applied");
            System.out.println("PASS insight "+op+" "+verb+" "+snap.source.version+" -> "+frame().image.version);
            return;
        }
        '''),
        ('import java.awt.Robot;', 'import com.shatteredpixel.shatteredpixeldungeon.InsightFixture;\n@original')])


GEAR = {'bottle': 'IDENTIFY', 'strength': 'DRINK', 'blade': 'EQUIP', 'leather': 'EQUIP', 'forge': 'UPGRADE'}
FORMS = {'THROWING_STONE': 'MIND', 'THROWING_KNIFE': 'MIND', 'HORN': 'SPIRIT', 'CHALICE': 'SPIRIT'}


GEAR.update({'grilled': 'EAT', 'stewed': 'EAT', 'frozen': 'EAT', 'phantom': 'EAT', 'pie': 'EAT'})
FORMS.update({'THROWING_SPIKE': 'MIND', 'THROWING_CLUB': 'MIND', 'THROWING_SPEAR': 'MIND', 'THROWING_HAMMER': 'MIND'})


GEAR.update({'berry': 'EAT', 'mail': 'EQUIP', 'scale': 'EQUIP', 'plate': 'EQUIP', 'earth': 'DRINK', 'arcane': 'DRINK', 'aqua': 'DRINK', 'might': 'DRINK', 'honey': 'DRINK'})
FORMS.update({'THROWING_BOLAS': 'MIND', 'THROWING_KUNAI': 'MIND', 'THROWING_JAVELIN': 'MIND', 'THROWING_TOMAHAWK': 'MIND', 'THROWING_TRIDENT': 'MIND'})


GEAR.update({'sunfruit': 'EAT', 'swift': 'EQUIP', 'bulk': 'EQUIP', 'metabolism': 'EQUIP', 'icy': 'DRINK', 'feather': 'DRINK', 'cleanse': 'DRINK', 'dragon': 'DRINK', 'gas': 'DRINK'})
FORMS.update({'FISHING_SPEAR': 'MIND', 'FORESIGHT': 'SPIRIT', 'THIEVERY': 'SPIRIT'})


GEAR.update({'raw': 'EAT', 'pasty': 'EAT', 'blizzard': 'THROW', 'caustic': 'THROW', 'electric': 'THROW', 'inferno': 'THROW', 'corrosion': 'THROW', 'smoke': 'THROW', 'storm': 'THROW'})
FORMS.update({'THROWING_DART': 'MIND', 'THROWING_STAR': 'MIND', 'ROSE': 'SPIRIT'})


def scenarios(ui):
    yield from GEAR.items()
    for form, kind in FORMS.items():
        if ui:
            yield form, '-'
        else:
            yield 'select-'+form, kind+'_FORM'
            yield 'cast-'+form, 'TRINITY_'+kind


def check_transaction(root, feature, seat, verb):
    import json
    path = root/'cloud/insight'/f'{feature}{seat}.json'
    data = json.loads(path.read_text())
    assert (data['scenario'], data['verb'], data['seat']) == (feature, verb, seat)
    receipt = data['receipt']
    tag, seq, origin, actor, turn, old, new, result = receipt.split()
    assert (tag, result, int(origin)) == ('RESULT', 'APPLIED', seat)
    assert min(int(seq), int(actor), int(data['handle'])) > 0 and int(turn) >= 0
    assert int(new) == int(old)+1 and int(data['resumed']) >= int(new)
    assert int(data['final']) == int(data['resumed'])+1
    before, after = map(int, data['HEAD'].split('->'))
    assert after > before > 0 and data['authenticated'] == '2' and data['next'] == 'WAIT'
    assert int(data['count']) == int(feature not in GEAR)
    cell = int(data['cell'])
    if feature.startswith('select-'):
        assert cell < 0
    elif verb in ('DRINK','EQUIP','EAT'):
        assert cell == 0
    else:
        assert cell > 0
    prefix = f'PASS {feature} seat={seat} {verb} {receipt} '
    line, = [s for s in (root/'checks/insight.log').read_text().splitlines() if s.startswith(prefix)]
    assert dict(part.split('=') for part in line[len(prefix):].split()) == {
        key: value for key, value in data.items() if key not in {'seat','receipt','scenario','verb'}}
    return path, int(origin)


if __name__ == '__main__':
    if sys.argv[1:] in (['--list-cases','desktop'], ['--list-cases','tcp']):
        for op, verb in scenarios(sys.argv[2]=='desktop'):
            print(op, verb)
    else:
        prepare(*map(Path, sys.argv[1:]))
