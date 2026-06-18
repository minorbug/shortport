package com.shortport.radio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.Station

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReceiverModal(stations: List<Station>, current: Station, onSelect: (Station) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val classified = remember(stations) { stations.map { it to continentOf(it.location) } }
    val filtered = remember(classified, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) classified
        else classified.filter { (s, _) -> s.name.lowercase().contains(q) || s.location.lowercase().contains(q) }
    }
    val grouped = remember(filtered) { filtered.groupBy({ it.second }, { it.first }) }
    val order = listOf("North America", "Europe", "Asia", "Oceania", "South America", "Africa", "Other")
        .filter { grouped.containsKey(it) }

    Box(Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(top = 40.dp).fillMaxWidth(0.92f).fillMaxHeight(0.9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(Graphite1, Graphite3)))
                .border(1.dp, Color.Black, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("SELECT RECEIVER", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 4.sp)
                Spacer(Modifier.weight(1f))
                Text("${filtered.size} of ${stations.size}", color = InkDim, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                Spacer(Modifier.width(16.dp))
                Box(
                    Modifier.width(44.dp).height(44.dp).clip(RoundedCornerShape(6.dp))
                        .background(Brush.verticalGradient(listOf(KeyTop, KeyBot)))
                        .border(1.dp, KeyEdge, RoundedCornerShape(6.dp)).clickable { onClose() },
                    contentAlignment = Alignment.Center,
                ) { Text("✕", color = Amber, fontSize = 20.sp) }
            }
            Spacer(Modifier.height(14.dp))
            SearchField(query) { query = it }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                order.forEach { cont ->
                    val list = grouped.getValue(cont)
                    stickyHeader { GroupHeader(cont, list.size) }
                    items(list) { s -> ReceiverRow(s, s.host == current.host) { onSelect(s) } }
                }
                if (order.isEmpty()) item {
                    Text("no receivers match \"$query\"", color = InkDim, fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF0E0F11)).border(1.dp, KeyEdge, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⌕", color = Amber, fontSize = 20.sp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("search name or location…", color = Color(0xFF55585A), fontSize = 15.sp)
            BasicTextField(
                value = query, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = Ink, fontSize = 15.sp), cursorBrush = SolidColor(Amber),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) Text("✕", color = InkDim, fontSize = 16.sp, modifier = Modifier.clickable { onChange("") })
    }
}

@Composable
private fun GroupHeader(continent: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().background(Graphite2).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(continent.uppercase(), color = Amber, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 3.sp)
        Spacer(Modifier.width(10.dp))
        Text("$count", color = InkDim, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

@Composable
private fun ReceiverRow(s: Station, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF2C2F33), Color(0xFF1C1E21))))
            .border(1.dp, if (isCurrent) Amber else KeyEdge, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.name, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
            Text(s.location, color = InkDim, fontSize = 12.sp, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        if (isCurrent) Text("● TUNED", color = Amber, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        else if (s.usersMax > 0) Text("${s.usersMax - s.users}/${s.usersMax}", color = Amber,
            fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}
