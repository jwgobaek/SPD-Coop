package com.shatteredpixel.shatteredpixeldungeon;

import com.watabou.utils.Bundle;
import org.junit.Test;
import static org.junit.Assert.*;

public class SurveyRoundTripTest extends HeadlessDungeon {
    @Test public void carvedEncounterKeepsEachSeatsTerrain() {
        for(int seat=0;seat<2;seat++) {
            Bundle before;
            int[][] memory=new int[2][];
            try(var g=SkeletonInsertTest.room()) {
                CoopMageTest.encounter(g,seat);
                for(int i=0;i<2;i++) memory[i]=snapshot(g.observe(i));
                before=g.checkpoint();
            }
            for(int repeat=0;repeat<2;repeat++) {
                try(var g=CoopSession.restore(before)) {
                    for(int i=0;i<2;i++) assertArrayEquals(memory[i],snapshot(g.observe(i)));
                    before=g.checkpoint();
                }
            }
        }
    }

    private int[] snapshot(FloorKnowledge view) {
        int[] memory=new int[view.length()*4];
        for(int cell=0;cell<view.length();cell++) {
            memory[4*cell]=view.terrain(cell);
            memory[4*cell+1]=view.visited(cell)?1:0;
            memory[4*cell+2]=view.mapped(cell)?1:0;
            memory[4*cell+3]=view.visible(cell)?1:0;
            if(!view.visited(cell) && !view.mapped(cell)) assertEquals(-1,view.terrain(cell));
        }
        return memory;
    }
}
