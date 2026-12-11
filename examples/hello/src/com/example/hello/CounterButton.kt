package com.example.hello

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun CounterButton(taps: Int, onTap: () -> Unit) {
    Button(onClick = onTap) {
        Text(if (taps == 0) "Tap me" else "Tapped $taps times")
    }
}
