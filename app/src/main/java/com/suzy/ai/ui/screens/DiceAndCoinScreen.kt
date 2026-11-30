package com.suzy.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suzy.ai.ui.components.GlassCard
import com.suzy.ai.ui.theme.NeonCyan
import com.suzy.ai.ui.theme.NeonPink
import com.suzy.ai.ui.theme.NeonPurple
import com.suzy.ai.ui.theme.TextPrimary
import com.suzy.ai.ui.theme.TextSecondary
import java.security.SecureRandom

@Composable
fun DiceAndCoinScreen() {
    val rng = remember { SecureRandom() }

    // Coin state
    var coinSide by remember { mutableStateOf("HEADS") }
    var headsCount by remember { mutableIntStateOf(0) }
    var tailsCount by remember { mutableIntStateOf(0) }

    // Dice state
    var diceCount by remember { mutableIntStateOf(1) }
    var diceFaces by remember { mutableStateOf(listOf(6)) }
    var rollHistory by remember { mutableStateOf<List<String>>(emptyList()) }

    fun flipCoin() {
        val isHeads = rng.nextBoolean()
        if (isHeads) {
            coinSide = "HEADS"
            headsCount++
        } else {
            coinSide = "TAILS"
            tailsCount++
        }
    }

    fun rollDice() {
        val faces = (1..diceCount).map { rng.nextInt(6) + 1 }
        diceFaces = faces
        val total = faces.sum()
        val label = if (diceCount > 1) "${faces.joinToString(" + ")} = $total" else "Rolled $total"
        rollHistory = (listOf(label) + rollHistory).take(8)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Coin Flipper Card
        GlassCard(
            accentBorder = if (coinSide == "HEADS") NeonCyan else NeonPink,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.MonetizationOn, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("COIN FLIPPER", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background((if (coinSide == "HEADS") NeonCyan else NeonPink).copy(alpha = 0.22f))
                ) {
                    Text(
                        text = coinSide,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp
                    )
                }

                Text("Heads: $headsCount  •  Tails: $tailsCount", color = TextSecondary, fontSize = 11.sp)

                Button(
                    onClick = { flipCoin() },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("FLIP COIN", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }

        // Dice Roller Card
        GlassCard(accentBorder = NeonPurple, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = NeonPink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("DICE ROLLER (1–4 DICE)", color = NeonPink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 4).forEach { count ->
                        FilterChip(
                            selected = diceCount == count,
                            onClick = {
                                diceCount = count
                                diceFaces = (1..count).map { 6 }
                            },
                            label = { Text("${count}d6", fontSize = 11.sp) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    diceFaces.forEach { face ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeonPurple.copy(alpha = 0.28f))
                        ) {
                            Text(
                                text = face.toString(),
                                color = TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Text("Sum: ${diceFaces.sum()}", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)

                Button(
                    onClick = { rollDice() },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonPurple),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ROLL DICE", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                if (rollHistory.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("RECENT ROLLS: ${rollHistory.joinToString("  |  ")}", color = TextSecondary, fontSize = 10.sp)
                }
            }
        }
    }
}
