package com.example.reporti.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.reporti.R
import com.example.reporti.data.ReportResponse
import com.example.reporti.ui.notifications.NotificationHelper
import com.example.reporti.ui.priorityColor
import com.example.reporti.ui.statusColor
import kotlinx.coroutines.delay

private val STATUSES = listOf("RECEIVED", "IN_PROGRESS", "RESOLVED", "REJECTED")
private val PRIORITIES = listOf("URGENT", "NORMAL", "LOW")
private const val MAX_REASON = 1000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: HomeViewModel,
    modifier: Modifier = Modifier,
    bottomContentPadding: Dp = 0.dp,
    userRole: String = "citizen",
    highlightReportId: Long? = null,
    onReportHandled: () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    val results = state.filtered
    val canDispute = userRole == "citizen" || userRole == "admin"
    val context = LocalContext.current

    var disputeTarget by remember { mutableStateOf<ReportResponse?>(null) }
    var detailTarget by remember { mutableStateOf<ReportResponse?>(null) }
    var reason by remember { mutableStateOf("") }

    // Rechargement au lancement
    LaunchedEffect(Unit) { vm.load() }

    // Ouvre automatiquement le détail du signalement si transmis par Intent/notification
    LaunchedEffect(highlightReportId, state.reports) {
        if (highlightReportId != null && state.reports.isNotEmpty()) {
            val found = state.reports.firstOrNull { it.id == highlightReportId }
            if (found != null) {
                detailTarget = found
            }
        }
    }

    // La bannière disparaît toute seule après 3 secondes
    LaunchedEffect(state.disputeMessage, state.disputeError) {
        if (state.disputeMessage != null || state.disputeError != null) {
            delay(3000)
            vm.clearDisputeFeedback()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 16.dp)
    ) {
        Text("Reports", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = vm::onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search by title or description") },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Search",
                    modifier = Modifier.size(22.dp)
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        Spacer(Modifier.height(8.dp))

        // Category filter (the web list has it too)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.categories, key = { it.id }) { c ->
                FilterChip(
                    selected = state.categoryId == c.id,
                    onClick = { vm.onCategoryChange(if (state.categoryId == c.id) null else c.id) },
                    label = { Text(c.name) }
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(STATUSES) { s ->
                FilterChip(
                    selected = state.status == s,
                    onClick = { vm.onStatusChange(if (state.status == s) null else s) },
                    label = { Text(s.replace('_', ' ')) }
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(PRIORITIES) { p ->
                FilterChip(
                    selected = state.priority == p,
                    onClick = { vm.onPriorityChange(if (state.priority == p) null else p) },
                    label = { Text(p) }
                )
            }
            item {
                TextButton(onClick = { vm.reset() }) { Text("Reset") }
            }
        }

        Text("${results.size} report(s)", fontSize = 12.sp, color = Color.Gray)

        state.error?.let {
            Text("Error: $it", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            TextButton(onClick = { vm.load() }) { Text("Retry") }
        }

        state.disputeMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(msg, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton(
                        onClick = { vm.clearDisputeFeedback() },
                        modifier = Modifier.size(24.dp)
                    ) { Text("✕", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
        state.disputeError?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(err, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton(
                        onClick = { vm.clearDisputeFeedback() },
                        modifier = Modifier.size(24.dp)
                    ) { Text("✕", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (state.loading && state.reports.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (results.isEmpty() && state.error == null) {
            Text("No reports match your search.", color = Color.Gray, modifier = Modifier.padding(top = 16.dp))
        }

        val bottomPadding = if (bottomContentPadding > 0.dp) bottomContentPadding else 120.dp
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding)
        ) {
            items(results, key = { it.id }) { report ->
                ReportCard(
                    r = report,
                    categoryName = state.categoryName(report.categoryId),
                    showDisputeButton = canDispute,
                    onClick = { detailTarget = report },
                    onDispute = {
                        vm.clearDisputeFeedback()
                        reason = ""
                        disputeTarget = report
                    },
                )
            }
        }
    }

    // Dialogue de détail du signalement (ouvert directement si intent explicite de notification)
    detailTarget?.let { report ->
        AlertDialog(
            onDismissRequest = {
                detailTarget = null
                onReportHandled()
            },
            title = { Text("Signalement #${report.id}") },
            text = {
                Column {
                    Text(report.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            report.status.replace('_', ' '),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor(report.status)
                        )
                        Text("  •  ", fontSize = 13.sp, color = Color.Gray)
                        Text(
                            report.priority,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = priorityColor(report.priority)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(report.description, fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Catégorie : ${state.categoryName(report.categoryId)}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Text(
                        "Créé le : ${shortDate(report.createdAt)}",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    detailTarget = null
                    onReportHandled()
                }) {
                    Text("Fermer")
                }
            }
        )
    }

    // Dialogue de contestation
    disputeTarget?.let { report ->
        AlertDialog(
            onDismissRequest = { if (!state.disputing) disputeTarget = null },
            title = { Text("Contester la résolution") },
            text = {
                Column {
                    Text("#${report.id} · ${report.title}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Expliquez pourquoi ce signalement n'est pas réellement résolu. " +
                                "Il sera rouvert et l'agent en sera informé.",
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { if (it.length <= MAX_REASON) reason = it },
                        label = { Text("Justification") },
                        minLines = 3,
                        enabled = !state.disputing,
                        supportingText = { Text("${reason.length}/$MAX_REASON") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = reason.isNotBlank() && !state.disputing,
                    onClick = {
                        vm.dispute(report.id, reason)
                        // Déclenche une notification de réouverture avec un Intent explicite
                        NotificationHelper.sendReopenNotification(
                            context = context,
                            reportId = report.id,
                            title = "Réouverture du signalement #${report.id}",
                            message = "Votre contestation a été enregistrée. Le signalement a été rouvert."
                        )
                        disputeTarget = null
                    },
                ) { Text(if (state.disputing) "Envoi…" else "Envoyer") }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.disputing,
                    onClick = { disputeTarget = null },
                ) { Text("Annuler") }
            },
        )
    }
}

@Composable
private fun ReportCard(
    r: ReportResponse,
    categoryName: String,
    showDisputeButton: Boolean,
    onClick: () -> Unit,
    onDispute: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(r.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    r.status.replace('_', ' '),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor(r.status)
                )
                Text("  •  ", fontSize = 12.sp, color = Color.Gray)
                Text(
                    r.priority,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = priorityColor(r.priority)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text("$categoryName • ${shortDate(r.createdAt)}", fontSize = 12.sp, color = Color.Gray)

            if (showDisputeButton && r.status == "RESOLVED") {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onDispute, modifier = Modifier.fillMaxWidth()) {
                    Text("Contester")
                }
            }
        }
    }
}

private fun shortDate(iso: String?): String =
    iso?.take(10) ?: ""
