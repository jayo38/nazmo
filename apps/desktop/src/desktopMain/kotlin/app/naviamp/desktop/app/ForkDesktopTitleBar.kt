package app.naviamp.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import app.naviamp.desktop.platform.MinDesktopWindowHeightDp
import app.naviamp.desktop.platform.MinDesktopWindowWidthDp
import app.naviamp.ui.naviampAppIconPainter
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.Rectangle

/**
 * v54 (Nazmo): barra de título propia para Windows (estilo Spotify),
 * con arrastre, doble clic para maximizar/restaurar y redimensionado desde los bordes.
 */
@Composable
internal fun WindowScope.ForkWindowsChromeFrame(
    window: ComposeWindow,
    windowState: WindowState,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    val isMaximized = windowState.placement == WindowPlacement.Maximized
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0A0A0A))) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Barra de título estilo Spotify (38 dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(Color(0xFF0A0A0A)),
            ) {
                WindowDraggableArea(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { onToggleMaximize() })
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp),
                    ) {
                        Image(
                            painter = naviampAppIconPainter(),
                            contentDescription = "Nazmo",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Nazmo",
                            color = Color(0xFFD6D6D6),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                ForkTitleBarButton(
                    hoverColor = Color.White.copy(alpha = 0.10f),
                    onClick = onMinimize,
                ) { color ->
                    Canvas(Modifier.size(11.dp)) {
                        drawLine(color, Offset(0f, size.height * 0.55f), Offset(size.width, size.height * 0.55f), strokeWidth = 1.4f, cap = StrokeCap.Round)
                    }
                }
                ForkTitleBarButton(
                    hoverColor = Color.White.copy(alpha = 0.10f),
                    onClick = onToggleMaximize,
                ) { color ->
                    Canvas(Modifier.size(10.dp)) {
                        if (isMaximized) {
                            val d = 2.2f
                            drawRect(color, topLeft = Offset(0f, d), size = Size(size.width - d, size.height - d), style = Stroke(1.3f))
                            drawLine(color, Offset(d, 0f), Offset(size.width, 0f), strokeWidth = 1.3f)
                            drawLine(color, Offset(size.width, 0f), Offset(size.width, size.height - d), strokeWidth = 1.3f)
                        } else {
                            drawRect(color, topLeft = Offset.Zero, size = size, style = Stroke(1.3f))
                        }
                    }
                }
                ForkTitleBarButton(
                    hoverColor = Color(0xFFC42B1C),
                    onClick = onClose,
                ) { color ->
                    Canvas(Modifier.size(10.dp)) {
                        drawLine(color, Offset.Zero, Offset(size.width, size.height), strokeWidth = 1.5f, cap = StrokeCap.Round)
                        drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 1.5f, cap = StrokeCap.Round)
                    }
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                content()
            }
        }
        if (!isMaximized) {
            ForkWindowResizeEdges(window)
        }
    }
}

@Composable
private fun ForkTitleBarButton(
    hoverColor: Color,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(44.dp)
            .fillMaxHeight()
            .hoverable(interaction)
            .background(if (hovered) hoverColor else Color.Transparent)
            .clickable(onClick = onClick),
    ) {
        icon(if (hovered) Color.White else Color(0xFFB3B3B3))
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ForkWindowResizeEdges(window: ComposeWindow) {
    val edge = 5.dp
    val corner = 10.dp
    val minW = MinDesktopWindowWidthDp.toInt()
    val minH = MinDesktopWindowHeightDp.toInt()

    @Composable
    fun handle(modifier: Modifier, cursor: Int, dxLeft: Boolean = false, dxRight: Boolean = false, dyTop: Boolean = false, dyBottom: Boolean = false) {
        Box(
            modifier = modifier
                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor)))
                .pointerInput(dxLeft, dxRight, dyTop, dyBottom) {
                    var startBounds = Rectangle()
                    var startX = 0
                    var startY = 0
                    detectDragGestures(
                        onDragStart = {
                            startBounds = window.bounds
                            val pt = MouseInfo.getPointerInfo().location
                            startX = pt.x
                            startY = pt.y
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val pt = MouseInfo.getPointerInfo().location
                            val dx = pt.x - startX
                            val dy = pt.y - startY
                            var x = startBounds.x
                            var y = startBounds.y
                            var w = startBounds.width
                            var h = startBounds.height
                            if (dxLeft) {
                                val newW = (startBounds.width - dx).coerceAtLeast(minW)
                                x = startBounds.x + (startBounds.width - newW)
                                w = newW
                            }
                            if (dxRight) w = (startBounds.width + dx).coerceAtLeast(minW)
                            if (dyTop) {
                                val newH = (startBounds.height - dy).coerceAtLeast(minH)
                                y = startBounds.y + (startBounds.height - newH)
                                h = newH
                            }
                            if (dyBottom) h = (startBounds.height + dy).coerceAtLeast(minH)
                            window.setBounds(x, y, w, h)
                        },
                    )
                },
        )
    }

    handle(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(edge), Cursor.N_RESIZE_CURSOR, dyTop = true)
    handle(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(edge), Cursor.S_RESIZE_CURSOR, dyBottom = true)
    handle(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(edge), Cursor.W_RESIZE_CURSOR, dxLeft = true)
    handle(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(edge), Cursor.E_RESIZE_CURSOR, dxRight = true)
    handle(Modifier.align(Alignment.TopStart).size(corner), Cursor.NW_RESIZE_CURSOR, dxLeft = true, dyTop = true)
    handle(Modifier.align(Alignment.TopEnd).size(corner), Cursor.NE_RESIZE_CURSOR, dxRight = true, dyTop = true)
    handle(Modifier.align(Alignment.BottomStart).size(corner), Cursor.SW_RESIZE_CURSOR, dxLeft = true, dyBottom = true)
    handle(Modifier.align(Alignment.BottomEnd).size(corner), Cursor.SE_RESIZE_CURSOR, dxRight = true, dyBottom = true)
}
