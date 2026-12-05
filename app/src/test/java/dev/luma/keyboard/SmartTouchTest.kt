package dev.luma.keyboard

import dev.luma.keyboard.engine.*
import org.junit.Assert.*
import org.junit.Test

class SmartTouchTest {
    private val keys=listOf(TouchKey('a',0f,0f,1f,1f),TouchKey('b',1f,0f,2f,1f),TouchKey('c',2f,0f,3f,1f))
    @Test fun likelyNeighborWinsOnlyNearBoundaryAndCentersAlwaysStayLiteral() {
        val decoder=TouchDecoder(keys);val prior=mapOf('a' to .001,'b' to .999)
        assertEquals('b',decoder.resolve(.95f,.5f,'a',prior))
        assertEquals('a',decoder.resolve(.5f,.5f,'a',prior))
        assertEquals('a',decoder.resolve(.79f,.5f,'a',prior))
        for(key in keys)for(preferred in keys)assertEquals(key.letter,decoder.resolve(key.x,key.y,key.letter,mapOf(preferred.letter to 1.0)))
        assertEquals('a',decoder.resolve(.95f,.5f,'a',emptyMap()))
        assertEquals('a',decoder.resolve(.95f,.5f,'a',mapOf('a' to .5,'b' to .5)))
        assertEquals('a',decoder.resolve(Float.NaN,.5f,'a',prior))
    }
    @Test fun everyChangedHitStaysWithinTheBoundedNeighborRegion() {
        val decoder=TouchDecoder(keys)
        for(key in keys)for(i in 0..99)for(j in 0..19) {
            val x=key.left+(i+.5f)/100;val y=(j+.5f)/20
            val result=decoder.resolve(x,y,key.letter,mapOf('a' to .01,'b' to .98,'c' to .01))
            if(result!=key.letter) {
                val target=keys.first {it.letter==result}
                assertTrue(x>=target.left-.18f*target.width && x<=target.right+.18f*target.width)
                assertTrue(y>=target.top-.12f*target.height && y<=target.bottom+.12f*target.height)
            }
        }
    }
    @Test fun latinParamsKeepAnchorAndBoundedGrowthWhileVietnameseStaysConservative() {
        assertEquals(TouchParams(),TouchParams.forLanguage(InputLanguage.TELEX));assertEquals(TouchParams(),TouchParams.forLanguage(InputLanguage.VNI))
        val p=TouchParams.forLanguage(InputLanguage.ENGLISH);val decoder=TouchDecoder(keys,p)
        for(key in keys)for(i in 0..99)for(j in 0..19) {
            val x=key.left+(i+.5f)/100;val y=(j+.5f)/20
            val result=decoder.resolve(x,y,key.letter,mapOf('a' to .01,'b' to .98,'c' to .01))
            if(kotlin.math.abs(x-key.x)<=p.anchor && kotlin.math.abs(y-key.y)<=p.anchor)assertEquals(key.letter,result)
            if(result!=key.letter) { val target=keys.first {it.letter==result};assertTrue(x>=target.left-p.growX*target.width && x<=target.right+p.growX*target.width) }
        }
        assertEquals('b',decoder.resolve(.75f,.5f,'a',mapOf('a' to .001,'b' to .999)))
    }
    @Test fun nextKeyWeightsFollowRawVietnameseModifiersAndUnknownContextsFallBack() {
        val model=NextKeyModel(listOf(LexiconWord("the",7f),LexiconWord("there",6f),LexiconWord("three",4f),LexiconWord("tiếng",6f),LexiconWord("tiến",4f)))
        val en=model.predict("th",InputLanguage.ENGLISH);assertTrue(en.getValue('e')>en.getValue('r'))
        val telex=model.predict("tieeng",InputLanguage.TELEX);assertTrue(telex.getValue('s')>.9)
        val vni=model.predict("tie61n",InputLanguage.VNI);assertTrue(vni.getValue('g')>.9)
        val start=model.predict("",InputLanguage.ENGLISH);assertTrue(start.getValue('t')>.9 && start['z']==null || start.getValue('t')>(start['z'] ?: 0.0))
        assertTrue(model.predict("qzxqz",InputLanguage.ENGLISH).isEmpty())
        assertTrue(model.predict("ni",InputLanguage.CHINESE_PINYIN).isEmpty())
        assertThrows(java.util.concurrent.CancellationException::class.java){model.predict("th",InputLanguage.ENGLISH){throw java.util.concurrent.CancellationException()}}
    }
}
