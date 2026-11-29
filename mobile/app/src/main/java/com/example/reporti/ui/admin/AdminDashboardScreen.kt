package com.example.reporti.ui.admin

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.reporti.data.AdminPreferencesDataStore
import com.example.reporti.data.AdminRepository
import com.example.reporti.data.AdminStatsFilter
import com.example.reporti.data.AuthViewModel
import com.example.reporti.data.Category
import com.example.reporti.data.ReportRepository
import com.example.reporti.data.ReportResponse
import com.example.reporti.data.Sector
import com.example.reporti.data.toUserMessage
import com.example.reporti.ui.statusColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.OffsetDateTime

data class StatusStat(
    val status: String,
    val count: Int,
    val percentage: Float
)

data class CategoryStat(
    val categoryId: Long,
    val categoryName: String,
    val count: Int,
    val percentage: Float
)

data class SectorStat(
    val sectorId: Long,
    val sectorName: String,
    val count: Int,
    val percentage: Float
)

class AdminDashboardViewModel(application: Application) : AndroidViewModel(application) {

    data class State(
        val totalUsers: Int = 0,
        val agentsCount: Int = 0,
        val suspendedCount: Int = 0,
        val totalReports: Int = 0,
        val filteredReportsCount: Int = 0,
        val filter: AdminStatsFilter = AdminStatsFilter(),
        val categories: List<Category> = emptyList(),
        val sectors: List<Sector> = emptyList(),
        val allReports: List<ReportResponse> = emptyList(),
        val statusStats: List<StatusStat> = emptyList(),
        val categoryStats: List<CategoryStat> = emptyList(),
        val sectorStats: List<SectorStat> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
    )

    private val dataStore = AdminPreferencesDataStore(application)
    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init {
        // Collect DataStore saved filters & periods automatically when screen opens
        viewModelScope.launch {
            dataStore.statsFilterFlow.collect { savedFilter ->
                _state.update { it.copy(filter = savedFilter) }
                computeStatistics()
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val users = AdminRepository.listUsers()
                val reports = ReportRepository.getReports()
                val categories = ReportRepository.getCategories()
                val sectors = ReportRepository.getSectors()

                _state.update {
                    it.copy(
                        totalUsers = users.size,
                        agentsCount = users.count { u -> u.role == "agent" },
                        suspendedCount = users.count { u -> u.suspended },
                        totalReports = reports.size,
                        allReports = reports,
                        categories = categories,
                        sectors = sectors,
                        loading = false
                    )
                }
                computeStatistics()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    fun setPeriod(period: String) {
        val newFilter = _state.value.filter.copy(period = period)
        saveFilter(newFilter)
    }

    fun setCategoryFilter(categoryId: Long?) {
        val newFilter = _state.value.filter.copy(categoryId = categoryId)
        saveFilter(newFilter)
    }

    fun setSectorFilter(sectorId: Long?) {
        val newFilter = _state.value.filter.copy(sectorId = sectorId)
        saveFilter(newFilter)
    }

    fun setStatusFilter(status: String?) {
        val newFilter = _state.value.filter.copy(status = status)
        saveFilter(newFilter)
    }

    fun resetFilters() {
        saveFilter(AdminStatsFilter(period = "MONTH"))
    }

    private fun saveFilter(filter: AdminStatsFilter) {
        _state.update { it.copy(filter = filter) }
        viewModelScope.launch {
            dataStore.saveStatsFilter(filter)
        }
        computeStatistics()
    }

    private fun computeStatistics() {
        val s = _state.value
        val reports = s.allReports
        val filter = s.filter

        // Filter reports by Period, Category, Sector, and Status
        val filtered = reports.filter { report ->
            val matchesPeriod = isWithinPeriod(report.createdAt, filter.period)
            val matchesCategory = filter.categoryId == null || report.categoryId == filter.categoryId
            val matchesSector = filter.sectorId == null || report.sectorId == filter.sectorId
            val matchesStatus = filter.status == null || report.status.equals(filter.status, ignoreCase = true)

            matchesPeriod && matchesCategory && matchesSector && matchesStatus
        }

        val totalFiltered = filtered.size
        val repCount = if (totalFiltered > 0) totalFiltered.toFloat() else 1f

        // Compute Status breakdown
        val allStatuses = listOf("RECEIVED", "IN_PROGRESS", "RESOLVED", "REJECTED")
        val statusStats = allStatuses.map { status ->
            val count = filtered.count { it.status.equals(status, ignoreCase = true) }
            StatusStat(status, count, if (totalFiltered > 0) count.toFloat() / repCount else 0f)
        }

        // Compute Category breakdown
        val categoryStats = s.categories.map { category ->
            val count = filtered.count { it.categoryId == category.id }
            CategoryStat(category.id, category.name, count, if (totalFiltered > 0) count.toFloat() / repCount else 0f)
        }

        // Compute Sector breakdown
        val sectorStats = s.sectors.map { sector ->
            val count = filtered.count { it.sectorId == sector.id }
            val label = sector.name + (sector.zone?.let { z -> " ($z)" } ?: "")
            SectorStat(sector.id, label, count, if (totalFiltered > 0) count.toFloat() / repCount else 0f)
        }

        _state.update {
            it.copy(
                filteredReportsCount = totalFiltered,
                statusStats = statusStats,
                categoryStats = categoryStats,
                sectorStats = sectorStats
            )
        }
    }

    private fun isWithinPeriod(createdAtIso: String?, period: String): Boolean {
        if (createdAtIso.isNullOrBlank() || period == "ALL") return true
        return try {
            val date = OffsetDateTime.parse(createdAtIso)
            val now = OffsetDateTime.now()
            when (period) {
                "WEEK" -> date.isAfter(now.minusDays(7))
                "MONTH" -> date.isAfter(now.minusDays(30))
                "YEAR" -> date.isAfter(now.minusDays(365))
                else -> true
            }
        } catch (e: Exception) {
            true
        }
    }
}

@Composable
fun AdminDashboardScreen(
    bottomContentPadding: Dp,
    authVm: AuthViewModel,
    onNavigate: (AdminPage) -> Unit,
    vm: AdminDashboardViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.load() }
    val user = authVm.state.user

    val bottomPad = if (bottomContentPadding > 0.dp) bottomContentPadding else 120.dp

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomPad + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        item {
            Column {
                Text("Admin Dashboard", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                user?.let {
                    Spacer(Modifier.height(2.dp))
                    Text("Signed in as ${it.fullName}", color = Color.Gray, fontSize = 13.sp)
                }
            }
        }

        // Loading indicator
        if (state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        // Error message
        state.error?.let { message ->
            item {
                AdminBanner(message, isError = true)
            }
        }

        // Period Selection Chips (DataStore Persisted)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Period", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val periods = listOf("WEEK" to "Week", "MONTH" to "Month", "YEAR" to "Year", "ALL" to "All Time")
                    periods.forEach { (code, label) ->
                        FilterChip(
                            selected = state.filter.period == code,
                            onClick = { vm.setPeriod(code) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // Filters Section (DataStore Persisted)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Filters", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { vm.resetFilters() }) {
                            Text("Reset All", fontSize = 12.sp)
                        }
                    }

                    // Category Filter Chips
                    Text("Category", fontSize = 12.sp, color = Color.Gray)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.filter.categoryId == null,
                                onClick = { vm.setCategoryFilter(null) },
                                label = { Text("All") }
                            )
                        }
                        items(state.categories, key = { it.id }) { c ->
                            FilterChip(
                                selected = state.filter.categoryId == c.id,
                                onClick = { vm.setCategoryFilter(if (state.filter.categoryId == c.id) null else c.id) },
                                label = { Text(c.name) }
                            )
                        }
                    }

                    // Sector Filter Chips
                    Text("Sector", fontSize = 12.sp, color = Color.Gray)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.filter.sectorId == null,
                                onClick = { vm.setSectorFilter(null) },
                                label = { Text("All") }
                            )
                        }
                        items(state.sectors, key = { it.id }) { s ->
                            val label = s.name + (s.zone?.let { z -> " ($z)" } ?: "")
                            FilterChip(
                                selected = state.filter.sectorId == s.id,
                                onClick = { vm.setSectorFilter(if (state.filter.sectorId == s.id) null else s.id) },
                                label = { Text(label) }
                            )
                        }
                    }

                    // Status Filter Chips
                    Text("Status", fontSize = 12.sp, color = Color.Gray)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.filter.status == null,
                                onClick = { vm.setStatusFilter(null) },
                                label = { Text("All") }
                            )
                        }
                        val statuses = listOf("RECEIVED", "IN_PROGRESS", "RESOLVED", "REJECTED")
                        items(statuses) { status ->
                            FilterChip(
                                selected = state.filter.status == status,
                                onClick = { vm.setStatusFilter(if (state.filter.status == status) null else status) },
                                label = { Text(status.replace('_', ' ')) }
                            )
                        }
                    }
                }
            }
        }

        // Overview Stat Cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Overview", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile("Filtered", state.filteredReportsCount, Modifier.weight(1f))
                    StatTile("Total Rep.", state.totalReports, Modifier.weight(1f))
                    StatTile("Users", state.totalUsers, Modifier.weight(1f))
                    StatTile("Agents", state.agentsCount, Modifier.weight(1f))
                }
            }
        }

        // Statistics By Status
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Statistics by Status", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("${state.filteredReportsCount} report(s)", fontSize = 12.sp, color = Color.Gray)
                    }
                    Spacer(Modifier.height(12.dp))

                    state.statusStats.forEach { stat ->
                        val percentInt = (stat.percentage * 100).toInt()
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .background(statusColor(stat.status), CircleShape)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stat.status.replace('_', ' '),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    "${stat.count} ($percentInt%)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.Gray
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { stat.percentage },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = statusColor(stat.status),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Statistics By Category
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Statistics by Category", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))

                    if (state.categoryStats.isEmpty() && !state.loading) {
                        Text("No categories found.", fontSize = 13.sp, color = Color.Gray)
                    } else {
                        state.categoryStats.forEach { stat ->
                            val percentInt = (stat.percentage * 100).toInt()
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stat.categoryName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${stat.count} report(s) ($percentInt%)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.Gray
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { stat.percentage },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Statistics By Sector
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Statistics by Sector", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))

                    if (state.sectorStats.isEmpty() && !state.loading) {
                        Text("No sectors found.", fontSize = 13.sp, color = Color.Gray)
                    } else {
                        state.sectorStats.forEach { stat ->
                            val percentInt = (stat.percentage * 100).toInt()
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stat.sectorName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${stat.count} report(s) ($percentInt%)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.Gray
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { stat.percentage },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.tertiary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Management Navigation Section
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Manage", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                NavTile("Users", "All accounts — create, edit, suspend", onClick = { onNavigate(AdminPage.Users) })
                NavTile("Agents", "Agents and their assignment categories", onClick = { onNavigate(AdminPage.Agents) })
                NavTile("Categories", "Categories used when filing a report", onClick = { onNavigate(AdminPage.Categories) })
                NavTile("Assignments", "Dispatch received reports to agents", onClick = { onNavigate(AdminPage.Assignments) })
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), tonalElevation = 2.dp) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value.toString(),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = Color.Gray,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun NavTile(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = Color.Gray)
        }
    }
}