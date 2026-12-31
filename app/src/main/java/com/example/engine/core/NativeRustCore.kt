package com.example.engine.core

/**
 * Unified JNI bridge to the native Rust core engine (`native/kroma_core_rs/`, `libkroma_core_rs.so`).
 *
 * Centralizes native compute entrypoints for:
 * - Studio Filters (10 kernels)
 * - Selection, rotation, smart preview scale, quad convexity/interpolation, and BFS flood fill
 * - Brush stabilizer & Force Fade curves
 * - PSD PackBits RLE codec & DiffValidator image parity metrics
 * - TypeR-inspired script page detection and find/replace
 *
 * On JVM unit tests or environments without the compiled `.so` (no NDK/Rust toolchain),
 * [isLoaded] gracefully evaluates to `false` and callers execute pure-Kotlin fallback math.
 */
object NativeRustCore {
    val isLoaded: Boolean = try {
        System.loadLibrary("kroma_core_rs")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val coreVersion: String
        get() = if (isLoaded) {
            try {
                nativeCoreVersion()
            } catch (_: UnsatisfiedLinkError) {
                "Kotlin Fallback"
            }
        } else {
            "Kotlin Fallback"
        }

    fun applyFilter(
        src: IntArray,
        width: Int,
        height: Int,
        kindOrdinal: Int,
        p1: Float,
        p2: Float,
        p3: Float,
        selectionMask: BooleanArray?
    ): IntArray? {
        if (!isLoaded || width <= 0 || height <= 0) return null
        val maskBytes = selectionMask?.let { m ->
            ByteArray(m.size) { i -> if (m[i]) 1 else 0 }
        }
        return try {
            nativeApplyFilter(src, width, height, kindOrdinal, p1, p2, p3, maskBytes)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun floodFill(
        pixels: IntArray,
        width: Int,
        height: Int,
        startX: Int,
        startY: Int,
        fillArgb: Int,
        tolerance: Int,
        contiguous: Boolean
    ): Int? {
        if (!isLoaded) return null
        return try {
            nativeFloodFill(pixels, width, height, startX, startY, fillArgb, tolerance, contiguous)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun pointInPolygon(x: Float, y: Float, polyXy: FloatArray): Boolean? {
        if (!isLoaded) return null
        return try {
            nativePointInPolygon(x, y, polyXy)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun normalizeAngleDeg(deg: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeNormalizeAngle(deg)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun snapCanvasRotation(deg: Float, thresholdDeg: Float): Pair<Float, Boolean>? {
        if (!isLoaded) return null
        val out = try {
            nativeSnapRotation(deg, thresholdDeg)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to (out[1] > 0.5f)
    }

    fun rotatePoint(px: Float, py: Float, pivotX: Float, pivotY: Float, deg: Float): Pair<Float, Float>? {
        if (!isLoaded) return null
        val out = try {
            nativeRotatePoint(px, py, pivotX, pivotY, deg)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to out[1]
    }

    fun computeSmartPreviewScale(docW: Int, docH: Int, maxDim: Int, maxPixels: Long): Float? {
        if (!isLoaded) return null
        return try {
            nativeSmartPreviewScale(docW, docH, maxDim, maxPixels)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun isConvexQuad(pts8: FloatArray): Boolean? {
        if (!isLoaded || pts8.size < 8) return null
        return try {
            nativeIsConvexQuad(pts8)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun interpolateQuad(pts8: FloatArray, u: Float, v: Float): Pair<Float, Float>? {
        if (!isLoaded || pts8.size < 8) return null
        val out = try {
            nativeInterpolateQuad(pts8, u, v)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        if (out.size < 2) return null
        return out[0] to out[1]
    }

    /** Returns `[nextX, nextY, nextTraveled]`, or `null` inside lazy-string deadzone. */
    fun advanceStabilizer(
        anchorX: Float,
        anchorY: Float,
        traveled: Float,
        rawX: Float,
        rawY: Float,
        strength: Float,
        lazyStringNorm: Float
    ): FloatArray? {
        if (!isLoaded) return null
        return try {
            nativeAdvanceStabilizer(anchorX, anchorY, traveled, rawX, rawY, strength, lazyStringNorm)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun startFadeFactor(traveledNorm: Float, enabled: Boolean, fadeLength: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeStartFadeFactor(traveledNorm, enabled, fadeLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun symmetricFadeFactor(progress01: Float, fadeLength: Float): Float? {
        if (!isLoaded) return null
        return try {
            nativeSymmetricFadeFactor(progress01, fadeLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun decodePackBits(src: ByteArray, destLength: Int): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeDecodePackBits(src, destLength)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun encodePackBits(src: ByteArray): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeEncodePackBits(src)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Returns `[psnrDb, rmse, meanDeltaE, maxChannelDelta, matchPercent]` and populates [outHeat]. */
    fun compareImages(rendered: IntArray, reference: IntArray, outHeat: IntArray): DoubleArray? {
        if (!isLoaded) return null
        return try {
            nativeCompareImages(rendered, reference, outHeat)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Returns `Pair(pageNumber, label)` when a page header is detected, or `null` otherwise. */
    fun detectPageHeader(line: String): Pair<Int, String>? {
        if (!isLoaded) return null
        val raw = try {
            nativeDetectPageHeader(line)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        val sep = raw.indexOf('\t')
        if (sep <= 0) return null
        val num = raw.substring(0, sep).toIntOrNull() ?: return null
        return num to raw.substring(sep + 1)
    }

    /** Returns `Pair(replacedText, count)` when handled by Rust, or `null` to fall back to Kotlin. */
    fun findAndReplace(
        script: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean
    ): Pair<String, Int>? {
        if (!isLoaded) return null
        val raw = try {
            nativeFindAndReplace(script, query, replacement, caseSensitive)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        val nl = raw.indexOf('\n')
        if (nl <= 0) return null
        val count = raw.substring(0, nl).toIntOrNull() ?: return null
        return raw.substring(nl + 1) to count
    }

    fun inpaintDilatePx(width: Int, height: Int): Int? {
        if (!isLoaded) return null
        return try {
            nativeInpaintDilatePx(width, height)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun inpaintComponentsPacked(mask: BooleanArray, w: Int, h: Int): IntArray? {
        if (!isLoaded || w <= 0 || h <= 0 || mask.size < w * h) return null
        return try {
            nativeInpaintComponents(toBytes(mask), w, h)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun inpaintPlanWindowsPacked(rw: Int, rh: Int, hole: BooleanArray, netSize: Int): IntArray? {
        if (!isLoaded || rw <= 0 || rh <= 0 || netSize <= 0 || hole.size < rw * rh) return null
        return try {
            nativeInpaintPlanWindows(toBytes(hole), rw, rh, netSize)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun inpaintRun(
        rw: Int,
        rh: Int,
        hole: BooleanArray,
        unknown: BooleanArray?,
        r: IntArray,
        g: IntArray,
        b: IntArray,
        netSize: Int,
        runner: Any,
        isCancelled: Any,
        onWindow: Any
    ): Boolean? {
        if (!isLoaded || rw <= 0 || rh <= 0 || netSize <= 0 || hole.size < rw * rh) return null
        val unknownBytes = unknown?.let { toBytes(it) }
        return try {
            nativeInpaintRun(
                rw, rh, toBytes(hole), unknownBytes, r, g, b, netSize,
                runner, isCancelled, onWindow
            )
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun gifBuildPalette(): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeGifBuildPalette()
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun gifQuantize(argb: Int): Int? {
        if (!isLoaded) return null
        return try {
            nativeGifQuantize(argb)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun gifQuantizeFrame(argb: IntArray): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativeGifQuantizeFrame(argb)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun gifEncodeIndexed(
        width: Int,
        height: Int,
        frameData: ByteArray,
        frameCount: Int,
        delayCs: Int,
        loop: Boolean
    ): ByteArray? {
        if (!isLoaded || width <= 0 || height <= 0 || frameCount <= 0) return null
        return try {
            nativeGifEncodeIndexed(width, height, frameData, frameCount, delayCs, loop)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdEncodePackBitsPlane(plane: ByteArray, width: Int, height: Int): ByteArray? {
        if (!isLoaded || width < 0 || height < 0) return null
        return try {
            nativePsdEncodePackBitsPlane(plane, width, height)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdEncodePackBitsMerged(
        planesData: ByteArray,
        planeCount: Int,
        width: Int,
        height: Int
    ): ByteArray? {
        if (!isLoaded || planeCount <= 0 || width < 0 || height < 0) return null
        return try {
            nativePsdEncodePackBitsMerged(planesData, planeCount, width, height)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun curveLut256(xs: FloatArray, ys: FloatArray): FloatArray? {
        if (!isLoaded) return null
        return try {
            nativeCurveLut256(xs, ys)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun blendIfAlpha(
        srcLuma: Float,
        dstLuma: Float,
        thisBlack: Float,
        thisWhite: Float,
        underBlack: Float,
        underWhite: Float,
        feather: Float
    ): Float? {
        if (!isLoaded) return null
        return try {
            nativeBlendIfAlpha(srcLuma, dstLuma, thisBlack, thisWhite, underBlack, underWhite, feather)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun blendPixel(
        br: Float,
        bg: Float,
        bb: Float,
        sr: Float,
        sg: Float,
        sb: Float,
        modeOrdinal: Int,
        pixelSeed: Int
    ): FloatArray? {
        if (!isLoaded) return null
        return try {
            nativeBlendPixel(br, bg, bb, sr, sg, sb, modeOrdinal, pixelSeed)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun maskMorph(mask: BooleanArray, w: Int, h: Int, radius: Int, dilate: Boolean): BooleanArray? {
        if (!isLoaded || w <= 0 || h <= 0 || mask.size < w * h) return null
        return try {
            nativeMaskMorph(toBytes(mask), w, h, radius, dilate)?.let { fromBytes(it) }
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun maskDownsampleAnyHit(
        mask: BooleanArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): BooleanArray? {
        if (!isLoaded || srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0 || mask.size < srcW * srcH) return null
        return try {
            nativeMaskDownsampleAnyHit(toBytes(mask), srcW, srcH, dstW, dstH)?.let { fromBytes(it) }
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun applyContourAlpha(pixels: IntArray, lut: IntArray): Boolean? {
        if (!isLoaded || lut.size < 256) return null
        return try {
            nativeApplyContourAlpha(pixels, lut)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun applyNoiseAlpha(pixels: IntArray, noise: Float): Boolean? {
        if (!isLoaded) return null
        return try {
            nativeApplyNoiseAlpha(pixels, noise)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun linearGradientPixels(w: Int, h: Int, colors: IntArray, angleDeg: Float): IntArray? {
        if (!isLoaded || w <= 0 || h <= 0) return null
        return try {
            nativeLinearGradient(w, h, colors, angleDeg)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdDecodeChannelPlane(
        compression: Int,
        payload: ByteArray,
        width: Int,
        height: Int
    ): ByteArray? {
        if (!isLoaded || width <= 0 || height <= 0) return null
        return try {
            nativePsdDecodeChannelPlane(compression, payload, width, height)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdBuildBitmapPixels(
        rPlane: ByteArray,
        gPlane: ByteArray?,
        bPlane: ByteArray?,
        aPlane: ByteArray?,
        width: Int,
        height: Int
    ): IntArray? {
        if (!isLoaded || width <= 0 || height <= 0) return null
        return try {
            nativePsdBuildBitmapPixels(rPlane, gPlane, bPlane, aPlane, width, height)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdBuildMaskPixels(
        maskPlane: ByteArray,
        mw: Int,
        mh: Int,
        maskLeft: Int,
        maskTop: Int,
        defaultColor: Int,
        docW: Int,
        docH: Int
    ): IntArray? {
        if (!isLoaded || docW <= 0 || docH <= 0) return null
        return try {
            nativePsdBuildMaskPixels(maskPlane, mw, mh, maskLeft, maskTop, defaultColor, docW, docH)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** First-run character style of a Photoshop EngineData blob, as a JSON object. */
    fun psdTextStyle(engineData: ByteArray): String? {
        if (!isLoaded || engineData.isEmpty()) return null
        return try {
            nativePsdTextStyle(engineData)?.toString(Charsets.UTF_8)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** See `jni_bridge/psd_text.rs` for the layout of [runs] and [fontNames]. */
    fun psdBuildEngineData(
        text: String,
        fontNames: List<String>,
        runs: IntArray,
        justification: Int,
        tracking: Float,
        leadingPerSize: Float
    ): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativePsdBuildEngineData(
                text.toByteArray(Charsets.UTF_8),
                fontNames.joinToString("\n").toByteArray(Charsets.UTF_8),
                runs, justification, tracking, leadingPerSize
            )
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Preview-only motion prediction. Returns predicted (x,y) or null. */
    fun predictMotion(
        lastX: Float, lastY: Float,
        vx: Float, vy: Float,
        ax: Float, ay: Float,
        historyCount: Int,
        invalidated: Boolean,
        horizonMs: Long,
        maxHorizonMs: Long
    ): Pair<Float, Float>? {
        if (!isLoaded) return null
        return try {
            val out = nativePredictMotion(lastX, lastY, vx, vy, ax, ay, historyCount, invalidated, horizonMs, maxHorizonMs)
            if (out == null || out.size < 2) null else out[0] to out[1]
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Index of the installed font with the same family and style, or -1. */
    fun psdMatchFont(wanted: String, installed: List<String>): Int {
        if (!isLoaded || installed.isEmpty()) return -1
        return try {
            nativePsdMatchFont(
                wanted.toByteArray(Charsets.UTF_8),
                installed.joinToString("\n") { it.replace('\n', ' ') }.toByteArray(Charsets.UTF_8)
            )
        } catch (_: UnsatisfiedLinkError) {
            -1
        }
    }

    fun psdDecodeAdjustment(key: String, data: ByteArray): FloatArray? {
        if (!isLoaded) return null
        return try {
            nativePsdDecodeAdjustment(key.toByteArray(Charsets.US_ASCII), data)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun psdEncodeAdjustment(key: String, values: FloatArray): ByteArray? {
        if (!isLoaded) return null
        return try {
            nativePsdEncodeAdjustment(key.toByteArray(Charsets.US_ASCII), values)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    /** Restores preserved data and optionally converts to PSB. Returns (file, layers that lost data). */
    fun psdFinishExport(exported: ByteArray, original: ByteArray?, psb: Boolean): Pair<ByteArray, Int>? {
        if (!isLoaded) return null
        val out = try {
            nativePsdFinishExport(exported, original, psb)
        } catch (_: UnsatisfiedLinkError) {
            null
        } ?: return null
        val dropped = java.nio.ByteBuffer.wrap(out, 0, 4).int
        return out.copyOfRange(4, out.size) to dropped
    }

    fun psdParseHeader(bytes: ByteArray): LongArray? {
        if (!isLoaded || bytes.isEmpty()) return null
        return try {
            nativePsdParseHeader(bytes)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    private fun toBytes(src: BooleanArray): ByteArray {
        val out = ByteArray(src.size)
        for (i in src.indices) if (src[i]) out[i] = 1
        return out
    }

    private fun fromBytes(src: ByteArray): BooleanArray {
        val out = BooleanArray(src.size)
        for (i in src.indices) out[i] = src[i].toInt() != 0
        return out
    }

    private external fun nativePredictMotion(
        lastX: Float, lastY: Float,
        vx: Float, vy: Float,
        ax: Float, ay: Float,
        historyCount: Int,
        invalidated: Boolean,
        horizonMs: Long,
        maxHorizonMs: Long
    ): FloatArray?

    private external fun nativeCoreVersion(): String

    private external fun nativeApplyFilter(
        srcArr: IntArray,
        w: Int,
        h: Int,
        kindOrdinal: Int,
        p1: Float,
        p2: Float,
        p3: Float,
        maskBytes: ByteArray?
    ): IntArray?

    private external fun nativeFloodFill(
        pixelsArr: IntArray,
        w: Int,
        h: Int,
        sx: Int,
        sy: Int,
        fillArgb: Int,
        tolerance: Int,
        contiguous: Boolean
    ): Int

    private external fun nativePointInPolygon(x: Float, y: Float, polyXy: FloatArray): Boolean

    private external fun nativeNormalizeAngle(deg: Float): Float

    private external fun nativeSnapRotation(deg: Float, threshold: Float): FloatArray?

    private external fun nativeRotatePoint(
        px: Float,
        py: Float,
        pivotX: Float,
        pivotY: Float,
        deg: Float
    ): FloatArray?

    private external fun nativeSmartPreviewScale(
        docW: Int,
        docH: Int,
        maxDim: Int,
        maxPixels: Long
    ): Float

    private external fun nativeIsConvexQuad(pts8: FloatArray): Boolean

    private external fun nativeInterpolateQuad(pts8: FloatArray, u: Float, v: Float): FloatArray?

    private external fun nativeAdvanceStabilizer(
        ax: Float,
        ay: Float,
        traveled: Float,
        rawX: Float,
        rawY: Float,
        strength: Float,
        lazyString: Float
    ): FloatArray?

    private external fun nativeStartFadeFactor(
        traveled: Float,
        enabled: Boolean,
        fadeLen: Float
    ): Float

    private external fun nativeSymmetricFadeFactor(progress: Float, fadeLen: Float): Float

    private external fun nativeDecodePackBits(srcArr: ByteArray, destLen: Int): ByteArray?

    private external fun nativeEncodePackBits(srcArr: ByteArray): ByteArray?

    private external fun nativeCompareImages(
        renderedArr: IntArray,
        referenceArr: IntArray,
        outHeatArr: IntArray
    ): DoubleArray?

    private external fun nativeDetectPageHeader(line: String): String?

    private external fun nativeFindAndReplace(
        script: String,
        query: String,
        replacement: String,
        caseSensitive: Boolean
    ): String?

    private external fun nativeInpaintDilatePx(width: Int, height: Int): Int

    private external fun nativeInpaintComponents(mask: ByteArray, w: Int, h: Int): IntArray?

    private external fun nativeInpaintPlanWindows(
        hole: ByteArray,
        rw: Int,
        rh: Int,
        netSize: Int
    ): IntArray?

    private external fun nativeInpaintRun(
        rw: Int,
        rh: Int,
        hole: ByteArray,
        unknown: ByteArray?,
        r: IntArray,
        g: IntArray,
        b: IntArray,
        netSize: Int,
        runner: Any,
        isCancelled: Any,
        onWindow: Any
    ): Boolean

    private external fun nativeGifBuildPalette(): ByteArray?

    private external fun nativeGifQuantize(argb: Int): Int

    private external fun nativeGifQuantizeFrame(argb: IntArray): ByteArray?

    private external fun nativeGifEncodeIndexed(
        width: Int,
        height: Int,
        frameData: ByteArray,
        frameCount: Int,
        delayCs: Int,
        loop: Boolean
    ): ByteArray?

    private external fun nativePsdEncodePackBitsPlane(
        plane: ByteArray,
        width: Int,
        height: Int
    ): ByteArray?

    private external fun nativePsdEncodePackBitsMerged(
        planesData: ByteArray,
        planeCount: Int,
        width: Int,
        height: Int
    ): ByteArray?

    private external fun nativeCurveLut256(xs: FloatArray, ys: FloatArray): FloatArray?

    private external fun nativeBlendIfAlpha(
        srcLuma: Float,
        dstLuma: Float,
        thisBlack: Float,
        thisWhite: Float,
        underBlack: Float,
        underWhite: Float,
        feather: Float
    ): Float

    private external fun nativeBlendPixel(
        br: Float,
        bg: Float,
        bb: Float,
        sr: Float,
        sg: Float,
        sb: Float,
        modeOrdinal: Int,
        pixelSeed: Int
    ): FloatArray?

    private external fun nativeMaskMorph(
        mask: ByteArray,
        w: Int,
        h: Int,
        radius: Int,
        dilate: Boolean
    ): ByteArray?

    private external fun nativeMaskDownsampleAnyHit(
        mask: ByteArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): ByteArray?

    private external fun nativeApplyContourAlpha(pixels: IntArray, lut: IntArray): Boolean

    private external fun nativeApplyNoiseAlpha(pixels: IntArray, noise: Float): Boolean

    private external fun nativeLinearGradient(
        w: Int,
        h: Int,
        colors: IntArray,
        angleDeg: Float
    ): IntArray?

    private external fun nativePsdDecodeChannelPlane(
        compression: Int,
        payload: ByteArray,
        width: Int,
        height: Int
    ): ByteArray?

    private external fun nativePsdBuildBitmapPixels(
        rPlane: ByteArray,
        gPlane: ByteArray?,
        bPlane: ByteArray?,
        aPlane: ByteArray?,
        width: Int,
        height: Int
    ): IntArray?

    private external fun nativePsdBuildMaskPixels(
        maskPlane: ByteArray,
        mw: Int,
        mh: Int,
        maskLeft: Int,
        maskTop: Int,
        defaultColor: Int,
        docW: Int,
        docH: Int
    ): IntArray

    private external fun nativePsdParseHeader(bytes: ByteArray): LongArray?
    private external fun nativePsdTextStyle(engineData: ByteArray): ByteArray?
    private external fun nativePsdBuildEngineData(
        text: ByteArray, fonts: ByteArray, runs: IntArray, justification: Int,
        tracking: Float, leadingPerSize: Float
    ): ByteArray?
    private external fun nativePsdMatchFont(wanted: ByteArray, installed: ByteArray): Int
    private external fun nativePsdDecodeAdjustment(key: ByteArray, data: ByteArray): FloatArray?
    private external fun nativePsdEncodeAdjustment(key: ByteArray, values: FloatArray): ByteArray?
    private external fun nativePsdFinishExport(exported: ByteArray, original: ByteArray?, psb: Boolean): ByteArray?
}
