package com.robonavigators.glowsync.processing

import kotlin.math.pow
import kotlin.math.roundToInt

object ColorAdjust {
    /** Invalid stored settings fall back to the legacy neutral response. */
    fun normalizeGamma(value:Float):Float = if(value.isFinite()) value.coerceIn(.5f,2.5f) else 1f

    /** Build only when settings change. The neutral value keeps the old pipeline identical. */
    fun gammaTable(value:Float):ByteArray? {
        val gamma=normalizeGamma(value)
        if(gamma==1f) return null
        return ByteArray(256) { level ->
            ((level/255.0).pow(gamma.toDouble())*255.0).roundToInt().coerceIn(0,255).toByte()
        }
    }

    fun applyGamma(rgb:ByteArray,table:ByteArray?) {
        if(table==null) return
        require(table.size==256)
        for(i in rgb.indices) rgb[i]=table[rgb[i].toInt() and 255]
    }

    fun apply(rgb:ByteArray, brightness:Float, saturation:Float, red:Float=1f, green:Float=1f, blue:Float=1f) {
        require(rgb.size%3==0 && brightness in 0f..2f && saturation in 0f..2f)
        for(i in rgb.indices step 3) {
            val r=(rgb[i].toInt() and 255).toFloat(); val g=(rgb[i+1].toInt() and 255).toFloat(); val b=(rgb[i+2].toInt() and 255).toFloat()
            val gray=.2126f*r+.7152f*g+.0722f*b
            rgb[i]=((gray+(r-gray)*saturation)*brightness*red).toInt().coerceIn(0,255).toByte()
            rgb[i+1]=((gray+(g-gray)*saturation)*brightness*green).toInt().coerceIn(0,255).toByte()
            rgb[i+2]=((gray+(b-gray)*saturation)*brightness*blue).toInt().coerceIn(0,255).toByte()
        }
    }
}
