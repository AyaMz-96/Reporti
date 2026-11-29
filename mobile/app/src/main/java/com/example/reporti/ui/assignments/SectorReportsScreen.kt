package com.example.reporti.ui.assignments

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.reporti.data.AdminRepository
import com.example.reporti.data.ReportResponse
import com.example.reporti.data.toUserMessage
import com.example.reporti.ui.admin.AdminBanner
import com.example.reporti.ui.admin.AdminTopBar
import com.example.reporti.ui.priorityColor
import com.example.reporti.ui.statusColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SectorReportsUiState(
    val reports: List<ReportResponse> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

class SectorReportsViewModel : ViewModel() {
    private val _state = MutableStateFlow(SectorReportsUiState())
    val state = _state.asStateFlow()

    fun load(sectorId: Long?) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                _state.update { it.copy(reports = AdminRepository.getSectorReports(), loading = false) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _state.update { it.copy(loading = false, error = e.toUserMessage()) } }
        }
    }
}

private val STATUSES = listOf("RECEIVED", "IN_PROGRESS", "RESOLVED", "REJECTED")

/** Sector manager: read-only overview of the status of every report in their sector. */
@Composable
fun SectorReportsScreen(
    sectorId: Long?,
    bottomContentPadding: Dp,
    vm: SectorReportsViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var filter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sectorId) { vm.load(sectorId) }

    val visible = state.reports.filter { filter == null || it.status == filter }

    Column(Modifier.fillMaxSize()) {
        AdminTopBar("Sector reports")
        state.error?.let { AdminBanner(it, isError = true) }

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter == null,
                onClick = { filter = null },
                label = { Text("All (${state.reports.size})") },
            )
            STATUSES.forEach { s ->
                FilterChip(
                    selected = filter == s,
                    onClick = { filter = s },
                    label = { Text("${s.replace('_', ' ')} (${state.reports.count { it.status == s }})") },
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        when {
            state.loading && state.reports.isEmpty() ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            visible.isEmpty() ->
                Text("No reports found.", Modifier.padding(24.dp), color = Color.Gray)
            else -> LazyColumn(
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.id }) { report -> SectorReportRow(report) }
            }
        }
    }
}

@Composable
private fun SectorReportRow(report: ReportResponse) {
    Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("#${report.id} · ${report.title}", fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    report.status.replace('_', ' '),
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = statusColor(report.status),
                )
                Text(report.priority, fontSize = 12.sp, color = priorityColor(report.priority))
                Text(report.createdAt.take(10), fontSize = 12.sp, color = Color.Gray)
            }
        }
    }
}
