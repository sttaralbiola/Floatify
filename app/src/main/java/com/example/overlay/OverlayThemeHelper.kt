package com.example.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import com.example.data.BubbleThemeStyle

data class OverlayPalette(
    val glassBg: Int,
    val glassBgElevated: Int,
    val glassBorder: Int,
    val titleBarBg: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val accentSoft: Int,
    val actionButtonBg: Int,
    val danger: Int,
    val success: Int,
    val warn: Int,
    val orbOuter: Int,
    val orbMiddle: Int,
    val orbInner: Int
)

object OverlayThemeHelper {

    fun paletteFor(style: BubbleThemeStyle): OverlayPalette = when (style) {
        BubbleThemeStyle.OBSIDIAN_GLASS -> OverlayPalette(
            glassBg = Color.parseColor("#EB060709"),
            glassBgElevated = Color.parseColor("#F50D0E12"),
            glassBorder = Color.parseColor("#66E5E7EB"),
            titleBarBg = Color.parseColor("#F2111317"),
            textPrimary = Color.parseColor("#FFF4F4F6"),
            textSecondary = Color.parseColor("#FF9CA3AF"),
            accent = Color.parseColor("#FFF3F4F6"),
            accentSoft = Color.parseColor("#24FFFFFF"),
            actionButtonBg = Color.parseColor("#18FFFFFF"),
            danger = Color.parseColor("#FFF87171"),
            success = Color.parseColor("#FF4ADE80"),
            warn = Color.parseColor("#FFFBBF24"),
            orbOuter = Color.parseColor("#33FFFFFF"),
            orbMiddle = Color.parseColor("#66D4D4D8"),
            orbInner = Color.parseColor("#F5FFFFFF")
        )
        BubbleThemeStyle.TITANIUM_GREY -> OverlayPalette(
            glassBg = Color.parseColor("#EE181A1F"),
            glassBgElevated = Color.parseColor("#F520232A"),
            glassBorder = Color.parseColor("#88D1D5DB"),
            titleBarBg = Color.parseColor("#F5242830"),
            textPrimary = Color.parseColor("#FFF9FAFB"),
            textSecondary = Color.parseColor("#FFB0B7C3"),
            accent = Color.parseColor("#FFE5E7EB"),
            accentSoft = Color.parseColor("#2EFFFFFF"),
            actionButtonBg = Color.parseColor("#20FFFFFF"),
            danger = Color.parseColor("#FFF87171"),
            success = Color.parseColor("#FF4ADE80"),
            warn = Color.parseColor("#FFFBBF24"),
            orbOuter = Color.parseColor("#44E5E7EB"),
            orbMiddle = Color.parseColor("#88A1A7B3"),
            orbInner = Color.parseColor("#FFF9FAFB")
        )
        BubbleThemeStyle.STEALTH_SMOKE -> OverlayPalette(
            glassBg = Color.parseColor("#CC040405"),
            glassBgElevated = Color.parseColor("#E60A0B0D"),
            glassBorder = Color.parseColor("#44A1A7B3"),
            titleBarBg = Color.parseColor("#D90E1014"),
            textPrimary = Color.parseColor("#FFE5E7EB"),
            textSecondary = Color.parseColor("#FF8B929E"),
            accent = Color.parseColor("#FFD1D5DB"),
            accentSoft = Color.parseColor("#1FFFFFFF"),
            actionButtonBg = Color.parseColor("#14FFFFFF"),
            danger = Color.parseColor("#FFF87171"),
            success = Color.parseColor("#FF4ADE80"),
            warn = Color.parseColor("#FFFBBF24"),
            orbOuter = Color.parseColor("#2AFFFFFF"),
            orbMiddle = Color.parseColor("#52D1D5DB"),
            orbInner = Color.parseColor("#DDF4F4F6")
        )
        BubbleThemeStyle.FROST_LIGHT -> OverlayPalette(
            glassBg = Color.parseColor("#EBEDEEF2"),
            glassBgElevated = Color.parseColor("#F5F8F9FA"),
            glassBorder = Color.parseColor("#55181A1F"),
            titleBarBg = Color.parseColor("#F0E1E4EA"),
            textPrimary = Color.parseColor("#FF090A0D"),
            textSecondary = Color.parseColor("#FF4B5563"),
            accent = Color.parseColor("#FF181A1F"),
            accentSoft = Color.parseColor("#1E090A0D"),
            actionButtonBg = Color.parseColor("#14090A0D"),
            danger = Color.parseColor("#FFDC2626"),
            success = Color.parseColor("#FF15803D"),
            warn = Color.parseColor("#FFD97706"),
            orbOuter = Color.parseColor("#38090A0D"),
            orbMiddle = Color.parseColor("#66374151"),
            orbInner = Color.parseColor("#F0090A0D")
        )
    }

    fun roundedRect(
        fillColor: Int,
        radiusPx: Float,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillColor)
        cornerRadius = radiusPx
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }

    fun circle(
        fillColor: Int,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidthPx: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        ).toInt()

    fun dpf(context: Context, value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        )
}
