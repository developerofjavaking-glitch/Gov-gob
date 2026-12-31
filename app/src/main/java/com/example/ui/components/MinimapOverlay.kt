package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.CarBlip
import com.example.engine.MinimapCategory
import com.example.engine.MinimapRect
import com.example.engine.WorldData
import com.example.ui.theme.ExplorerCyan
import com.example.ui.theme.ExplorerGold
import com.example.ui.theme.ExplorerGoldBright
import com.example.ui.theme.ExplorerNavyStroke
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.cos
import kotlin.math.sin

private val MapBg = Color(0xE60B355B) // Deep ocean blue surrounding all sides
private val MapShallow = Color(0xFF1A7A8C)
private val MapSand = Color(0xFFE0C084)
private val MapIslandGreen = Color(0xFF2B603F)
private val MapWater = Color(0xFF1E5F8F)
private val MapPark = Color(0xFF33784C)
private val MapFountain = Color(0xFF4CA6D6)
private val MapRoad = Color(0xFF334155)
private val MapBuilding = Color(0xFF64748B)
private val MapCivic = Color(0xFF4C8E89)
private val MapHarbor = Color(0xFF9C7248)
private val MapCar = Color(0xFFF97316)

@Composable
fun MinimapOverlay(
    rects: List<MinimapRect>,
    playerX: Float,
    playerZ: Float,
    playerYawDeg: Float,
    collectedMask: Int,
    carBlips: List<CarBlip>,
    modifier: Modifier = Modifier
) {
    val mapDesc = stringResource(R.string.cd_minimap)
    val mapShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .size(116.dp)
            .clip(mapShape)
            .background(MapBg)
            .border(1.5.dp, ExplorerNavyStroke, mapShape)
            .semantics { contentDescription = mapDesc }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            // Expanded radar view showing city blocks, coastal ring, golden beaches, piers & ocean
            val pxPerMeter = w / 264f

            withTransform({
                rotate(degrees = -playerYawDeg, pivot = Offset(cx, cy))
                translate(left = cx - playerX * pxPerMeter, top = cy - playerZ * pxPerMeter)
            }) {
                // 1. Turquoise shallow water shelf around the island
                drawRoundRect(
                    color = MapShallow,
                    topLeft = Offset(-306f * pxPerMeter, -306f * pxPerMeter),
                    size = Size(612f * pxPerMeter, 612f * pxPerMeter),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(130f * pxPerMeter, 130f * pxPerMeter)
                )
                // 2. Golden sandy beach on all 4 sides & rounded corners
                drawRoundRect(
                    color = MapSand,
                    topLeft = Offset(-WorldData.SHORELINE_DIST * pxPerMeter, -WorldData.SHORELINE_DIST * pxPerMeter),
                    size = Size(WorldData.SHORELINE_DIST * 2f * pxPerMeter, WorldData.SHORELINE_DIST * 2f * pxPerMeter),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius((WorldData.ISLAND_CORNER_RADIUS + WorldData.BEACH_WIDTH) * pxPerMeter)
                )
                // 3. Expanded green coastal island base
                drawRoundRect(
                    color = MapIslandGreen,
                    topLeft = Offset(-WorldData.ISLAND_GREEN_HALF * pxPerMeter, -WorldData.ISLAND_GREEN_HALF * pxPerMeter),
                    size = Size(WorldData.ISLAND_GREEN_HALF * 2f * pxPerMeter, WorldData.ISLAND_GREEN_HALF * 2f * pxPerMeter),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(WorldData.ISLAND_CORNER_RADIUS * pxPerMeter)
                )
                // 4. Core city ground slab
                drawRect(
                    color = Color(0xFF475569).copy(alpha = 0.55f),
                    topLeft = Offset(-WorldData.CITY_CORE_HALF * pxPerMeter, -WorldData.CITY_CORE_HALF * pxPerMeter),
                    size = Size(WorldData.CITY_CORE_HALF * 2f * pxPerMeter, WorldData.CITY_CORE_HALF * 2f * pxPerMeter)
                )

                // Draw river & Central Park layers
                for (r in rects) {
                    if (r.category == MinimapCategory.WATER || r.category == MinimapCategory.PARK) {
                        val color = if (r.category == MinimapCategory.WATER) MapWater else MapPark
                        drawRect(
                            color = color,
                            topLeft = Offset(r.minX * pxPerMeter, r.minZ * pxPerMeter),
                            size = Size((r.maxX - r.minX) * pxPerMeter, (r.maxZ - r.minZ) * pxPerMeter)
                        )
                    }
                }
                // Central Park fountain circle
                drawCircle(
                    color = MapFountain,
                    radius = 5.5f * pxPerMeter,
                    center = Offset(-30f * pxPerMeter, 30f * pxPerMeter)
                )
                // Roads, coastal ring road & bridges
                for (r in rects) {
                    if (r.category == MinimapCategory.ROAD) {
                        drawRect(
                            color = MapRoad,
                            topLeft = Offset(r.minX * pxPerMeter, r.minZ * pxPerMeter),
                            size = Size((r.maxX - r.minX) * pxPerMeter, (r.maxZ - r.minZ) * pxPerMeter)
                        )
                    }
                }
                // Buildings
                for (r in rects) {
                    val color = when (r.category) {
                        MinimapCategory.BUILDING -> MapBuilding
                        MinimapCategory.CIVIC -> MapCivic
                        MinimapCategory.HARBOR -> MapHarbor
                        else -> continue
                    }
                    drawRect(
                        color = color,
                        topLeft = Offset(r.minX * pxPerMeter, r.minZ * pxPerMeter),
                        size = Size((r.maxX - r.minX) * pxPerMeter, (r.maxZ - r.minZ) * pxPerMeter)
                    )
                }

                // Coastal ring boulevard outline (matches rounded corner fillets!)
                val rc = WorldData.COASTAL_RING_COORD
                drawRoundRect(
                    color = MapRoad,
                    topLeft = Offset(-rc * pxPerMeter, -rc * pxPerMeter),
                    size = Size(rc * 2f * pxPerMeter, rc * 2f * pxPerMeter),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f * pxPerMeter),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = WorldData.ROAD_WIDTH * pxPerMeter)
                )

                // Moving AI traffic blips (yellow-green for Auto-rickshaws, racing orange for Sports Cars)
                for (car in carBlips) {
                    drawCircle(
                        color = if (car.isAuto) Color(0xFFFACC15) else MapCar,
                        radius = if (car.isAuto) 2.2.dp.toPx() else 2.5.dp.toPx(),
                        center = Offset(car.x * pxPerMeter, car.z * pxPerMeter)
                    )
                }

                // Northeast Coastal Lighthouse beacon marker (222, -218)
                drawCircle(
                    color = Color(0xFFEF4444),
                    radius = 3.2.dp.toPx(),
                    center = Offset(222f * pxPerMeter, -218f * pxPerMeter)
                )
                drawCircle(
                    color = Color.White,
                    radius = 1.6.dp.toPx(),
                    center = Offset(222f * pxPerMeter, -218f * pxPerMeter)
                )

                // Uncollected golden City Orb markers
                for (i in WorldData.COLLECTIBLE_ORBS.indices) {
                    if ((collectedMask and (1 shl i)) != 0) continue
                    val p = WorldData.COLLECTIBLE_ORBS[i]
                    val ox = p.x * pxPerMeter
                    val oz = p.z * pxPerMeter
                    drawCircle(
                        color = ExplorerGold.copy(alpha = 0.35f),
                        radius = 6.dp.toPx(),
                        center = Offset(ox, oz)
                    )
                    drawCircle(
                        color = ExplorerGoldBright,
                        radius = 3.2.dp.toPx(),
                        center = Offset(ox, oz)
                    )
                }
            }

            // Player directional chevron at center pointing UP
            val arrowSize = 6.5.dp.toPx()
            val arrowPath = Path().apply {
                moveTo(cx, cy - arrowSize)
                lineTo(cx + arrowSize * 0.72f, cy + arrowSize * 0.75f)
                lineTo(cx, cy + arrowSize * 0.32f)
                lineTo(cx - arrowSize * 0.72f, cy + arrowSize * 0.75f)
                close()
            }
            drawPath(arrowPath, color = ExplorerCyan)

            // Rotating North marker around minimap rim
            val northRad = Math.toRadians((-playerYawDeg - 90f).toDouble())
            val nr = w * 0.43f
            val nx = cx + (cos(northRad) * nr).toFloat()
            val ny = cy + (sin(northRad) * nr).toFloat()
            drawCircle(color = ExplorerGold, radius = 2.8.dp.toPx(), center = Offset(nx, ny))
        }

        // Subtle "N" indicator chip
        Text(
            text = "N",
            color = ExplorerGoldBright,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = JetBrainsMonoFamily,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}
