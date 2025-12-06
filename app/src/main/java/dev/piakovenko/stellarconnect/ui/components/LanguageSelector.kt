package dev.piakovenko.stellarconnect.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.piakovenko.stellarconnect.managers.LanguageManager
import dev.piakovenko.stellarconnect.ui.theme.CosmicPurple
import dev.piakovenko.stellarconnect.R

@Composable
fun LanguageSelector(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentLanguage by LanguageManager.currentLanguage.collectAsState()
    var isExpanded by remember { mutableStateOf(false) }
    
    val supportedLanguages = remember { LanguageManager.getSupportedLanguages() }
    val currentLanguageInfo = LanguageManager.getCurrentLanguageInfo()
    
    Box(modifier = modifier) {
        // Language selector button - wrapped like an IconButton for proper alignment
        Box(
            modifier = Modifier
                .size(48.dp) // Same size as IconButton
                .clickable { isExpanded = !isExpanded }
                .background(
                    color = Color.White.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Flag emoji - sized to match icon button content
                Text(
                    text = currentLanguageInfo.flag,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 18.sp
                    )
                )
                
                // Dropdown arrow
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                    contentDescription = stringResource(R.string.cd_language_selector),
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        
        // Language dropdown
        if (isExpanded) {
            Popup(
                onDismissRequest = { isExpanded = false },
                properties = PopupProperties(
                    focusable = true,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true
                )
            ) {
                Box(
                    modifier = Modifier
                        .width(160.dp)
                        .heightIn(max = 280.dp)
                        .background(
                            color = Color(0xFF1E293B).copy(alpha = 0.95f),
                        )
                        .border(
                            width = 0.dp,
                            color = Color.Transparent,
                        )
                ) {
                    LazyColumn(
                        modifier = Modifier.padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        items(supportedLanguages.toList()) { (code, languageInfo) ->
                            LanguageItem(
                                languageInfo = languageInfo,
                                isSelected = code == currentLanguage,
                                onClick = {
                                    LanguageManager.setLanguage(context, code)
                                    isExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageItem(
    languageInfo: LanguageManager.LanguageInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .background(
                if (isSelected) CosmicPurple.copy(alpha = 0.2f) else Color.Transparent
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Flag
        Text(
            text = languageInfo.flag,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp
            )
        )
        
        // Language name
        Text(
            text = languageInfo.name,
            style = MaterialTheme.typography.bodySmall.copy(
                color = Color.White,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                fontSize = 12.sp
            ),
            modifier = Modifier.weight(1f)
        )
    }
}