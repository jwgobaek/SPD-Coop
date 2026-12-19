"""Exercise paid cooperative spell draws in the staged Desktop driver only."""
import runpy
import sys
from pathlib import Path
core, desktop, root = map(Path, sys.argv[1:])
runpy.run_path(str(Path(__file__).with_name('prepare-insight-ui.py')))['prepare'](core, desktop, root)
p=root/'PlayerGrowthTest.java'
s=p.read_text()
a='return InsightFixture.stage(g,stage.endsWith("1")?1:0,insight);'
assert s.count(a)==1
p.write_text(s.replace(a,'''{
            DrawFixture.prepare(g,stage.endsWith("1")?1:0,insight);
            return new StagedInput(g,"READ_SCROLL",0);
        }'''))
p=root/'CoopRenderSmoke.java'
s=p.read_text()
a='String op=System.getProperty("insight.scenario");'
assert s.count(a)==1
p.write_text(s.replace(a,a+'''
        if (op!=null && op.matches("identify|removecurse|transmutation")) {
            await(()->{
                var v=frame().dungeon;
                return v!=null && v.offered && v.belongings.stream().anyMatch(i->v.actions(i).contains("READ_SCROLL"));
            });
            var v=frame().dungeon;
            long original=frame().lastAction;
            var scroll=v.belongings.stream().filter(i->v.actions(i).contains("READ_SCROLL")).findFirst().orElseThrow();
            mapPoint(v,v.pos);
            shot("source");
            selectSource(scroll,"READ_SCROLL");
            await(()->"SPELL".equals(frame().image.rows.get("scrollphase")) && selectorOpen() && frame().lastAction>original && frame().pending==0);
            var choice=frame().dungeon;
            System.out.println("DRAW "+choice.source.rows.get("scrollkey"));
            if(!choice.source.rows.get("scrollkey").endsWith(op))throw new AssertionError(op);
            long read=frame().lastAction;
            var target=choice.belongings.stream().filter(i->i.slot.equals("BAG") && choice.source.rows.containsKey("scrollgear"+i.id)).findFirst().orElseThrow();
            shot("draw");
            boolean cancel=Boolean.getBoolean("trial.cancelDraw");
            if(cancel) {
                java.awt.Robot keyboard=new java.awt.Robot();
                keyboard.keyPress(java.awt.event.KeyEvent.VK_ESCAPE);
                keyboard.keyRelease(java.awt.event.KeyEvent.VK_ESCAPE);
            } else {
                if(target.bagIndex>0) openInventoryTab(target.bagIndex);
                press(inventoryPoint(target.id));
            }
            await(()->frame().lastAction>read && frame().image.version>choice.source.version && frame().pending==0 && "APPLIED".equals(frame().lastResult) && !frame().image.rows.containsKey("scrollphase"));
            if(frame().dungeon.belongings.stream().anyMatch(i->i.id==scroll.id))throw new AssertionError("unspent");
            shot(cancel?"cancelled":"applied");
            System.out.println("PASS choice "+op+(cancel?"-cancel":"")+" "+v.source.version+" -> "+choice.source.version+" -> "+frame().image.version);
            return;
        }'''))
