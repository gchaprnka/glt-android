package com.greglocaltime.glt.wear.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.glance.wear.GlanceWearWidget
import androidx.glance.wear.WearWidgetData
import androidx.glance.wear.core.ContainerInfo
import androidx.glance.wear.core.WearWidgetParams
import androidx.glance.wear.tooling.preview.RectangularAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.RoundAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.SquircleAllWidgetPreviewParams
import androidx.glance.wear.tooling.preview.WearWidgetPreview

/** Fixed Baltimore data (the previews can't read the DataStore). The time comes from the host clock. */
private class PreviewGltWidget : GlanceWearWidget() {
    override suspend fun provideWidgetData(context: Context, params: WearWidgetParams): WearWidgetData =
        GltWearWidget.document(
            GltWidgetModel(
                offsetWholeMinutes = -113,
                eyebrow = "SUNSET 8:00 PM",
                use24Hour = false,
                coordinates = "39.29°N, 76.61°W",
                offsetText = "-1.89h",
                isLarge = params.containerType == ContainerInfo.CONTAINER_TYPE_LARGE,
            ),
        )
}

@Preview(name = "Squircle", device = "spec:width=1000dp,height=1000dp,dpi=320")
@Composable
private fun GltWidgetSquirclePreview(
    @PreviewParameter(SquircleAllWidgetPreviewParams::class) params: WearWidgetParams,
) = WearWidgetPreview(PreviewGltWidget(), params)

@Preview(name = "Round", device = "spec:width=1000dp,height=1000dp,dpi=320")
@Composable
private fun GltWidgetRoundPreview(
    @PreviewParameter(RoundAllWidgetPreviewParams::class) params: WearWidgetParams,
) = WearWidgetPreview(PreviewGltWidget(), params)

/** Source for the picker PNGs in res/drawable-nodpi (448x168 small, 464x288 large). */
@Preview(name = "Widget Preview Asset", device = "spec:width=1000dp,height=1000dp,dpi=320")
@Composable
private fun GltWidgetCatalogPreview(
    @PreviewParameter(RectangularAllWidgetPreviewParams::class) params: WearWidgetParams,
) = WearWidgetPreview(PreviewGltWidget(), params)
