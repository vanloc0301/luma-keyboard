package dev.luma.keyboard.engine

import kotlin.math.abs
import kotlin.math.ln

/** The visible layout stays fixed. Only ambiguous letter-boundary taps can change their interpretation. */
data class TouchKey(val letter: Char,val left: Float,val top: Float,val right: Float,val bottom: Float) {
    val width get()=right-left
    val height get()=bottom-top
    val x get()=(left+right)/2
    val y get()=(top+bottom)/2
}

/**
 * Invisible key-target resizing (Bayesian touch model with anchored keys):
 * score(k) = -½·((x-μx)/σx·w)² - ½·((y-μy)/σy·h)² + λ·ln((P(k|prefix)+φ·max)/((1+φ)·max))
 * - Anchor: a tap in the central [anchor]×[anchor] box of the touched key is always that key.
 * - A neighbour can only win inside its own key grown by [growX]/[growY], when it is [minRatio]× more likely
 *   than the touched key, and beats it by [margin] nats. Defaults come from docs/systems/smart-touch.md.
 */
data class TouchParams(
    val anchor: Float=.30f,
    val sigmaX: Double=.40,
    val sigmaY: Double=.38,
    val lambda: Double=.38,
    val floor: Double=.025,
    val margin: Double=.10,
    val growX: Float=.18f,
    val growY: Float=.12f,
    val minRatio: Double=1.5
) {
    companion object {
        /** Tuned by TouchFormulaResearchTest (docs/systems/smart-touch.md). Telex/VNI keep the conservative shape:
         *  stronger settings barely helped and doubled harmed taps, because tone/modifier keys blur the prefix model. */
        val latin=TouchParams(anchor=.20f,lambda=.60,margin=.25,growX=.30f,growY=.20f)
        fun forLanguage(language: InputLanguage)=if(language.vietnamese)TouchParams() else latin
    }
}

class TouchDecoder(private val keys: List<TouchKey>,private val params: TouchParams=TouchParams()) {
    fun resolve(x: Float,y: Float,physical: Char,priors: Map<Char,Double>): Char {
        val p=params
        val original=keys.firstOrNull {it.letter==physical} ?: return physical
        if(!x.isFinite() || !y.isFinite() || priors.isEmpty() || original.width<=0 || original.height<=0)return physical
        if(x<original.left || x>=original.right || y<original.top || y>=original.bottom)return physical
        val ox=(x-original.x)/original.width;val oy=(y-original.y)/original.height
        if(abs(ox)<=p.anchor && abs(oy)<=p.anchor)return physical
        val max=priors.values.maxOrNull() ?: return physical
        if(!max.isFinite() || max<=0.0)return physical
        val floor=max*p.floor
        fun prior(c: Char)=priors[c]?.takeIf {it.isFinite() && it>0.0} ?: 0.0
        fun score(key: TouchKey): Double {
            val dx=(x-key.x)/(key.width*p.sigmaX);val dy=(y-key.y)/(key.height*p.sigmaY)
            return -.5*(dx*dx+dy*dy)+p.lambda*ln((prior(key.letter)+floor)/(max+floor))
        }
        var best=physical;val originalScore=score(original);var bestScore=originalScore
        val originalPrior=prior(physical)
        for(key in keys) {
            if(key.letter==physical || key.width<=0 || key.height<=0)continue
            // Bounded growth; never jump across a full key.
            if(x<key.left-p.growX*key.width || x>key.right+p.growX*key.width || y<key.top-p.growY*key.height || y>key.bottom+p.growY*key.height)continue
            if(prior(key.letter)<=originalPrior*p.minRatio)continue
            val candidate=score(key)
            if(candidate>bestScore){best=key.letter;bestScore=candidate}
        }
        return if(bestScore>originalScore+p.margin)best else physical
    }
}
