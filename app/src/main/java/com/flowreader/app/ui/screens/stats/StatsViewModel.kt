package com.flowreader.app.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.flowreader.app.domain.model.DailyStats
import com.flowreader.app.domain.model.ReadingReport
import com.flowreader.app.domain.model.ReadingSummary
import com.flowreader.app.domain.repository.ReadingStatsRepository
import com.flowreader.app.domain.repository.BookRepository
import com.flowreader.app.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StatsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val todayReadTime: Long = 0,
    val todayReadPages: Int = 0,
    val totalReadTime: Long = 0,
    val totalReadPages: Int = 0,
    val totalBooks: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val recentDailyStats: List<DailyStats> = emptyList(),
    val weeklyGoalMinutes: Int = 210,
    val monthlyGoalMinutes: Int = 900,
    val weeklyReport: ReadingReport? = null,
    val monthlyReport: ReadingReport? = null
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val readingStatsRepository: ReadingStatsRepository,
    private val bookRepository: BookRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatsUiState())
    val uiState: StateFlow<StatsUiState> = _uiState.asStateFlow()
    private var statsJob: Job? = null

    init {
        loadStats()
    }

    private fun loadStats() {
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                readingStatsRepository.getRecentDailyStats(7).collect { dailyStats ->
                    // The stats tab used to await nine Room/DataStore queries one after another on
                    // every entry, leaving the loading spinner up long after the tap. Run the
                    // independent reads concurrently; the UI only waits for the slowest one.
                    val snapshot = coroutineScope {
                        val todayReadTime = async { readingStatsRepository.getTodayReadTime() }
                        val todayReadPages = async { readingStatsRepository.getTodayReadPages() }
                        val totalReadTime = async { readingStatsRepository.getTotalReadTime() }
                        val totalReadPages = async { readingStatsRepository.getTotalReadPages() }
                        val summary = async { readingStatsRepository.getReadingSummary() }
                        val weeklyGoal = async { settingsRepository.getWeeklyReadingGoal().first() }
                        val monthlyGoal = async { settingsRepository.getMonthlyReadingGoal().first() }
                        val weeklyReport = async { readingStatsRepository.getReadingReport(7) }
                        val monthlyReport = async { readingStatsRepository.getReadingReport(30) }
                        StatsSnapshot(
                            todayReadTime = todayReadTime.await(),
                            todayReadPages = todayReadPages.await(),
                            totalReadTime = totalReadTime.await(),
                            totalReadPages = totalReadPages.await(),
                            summary = summary.await(),
                            weeklyGoalMinutes = weeklyGoal.await(),
                            monthlyGoalMinutes = monthlyGoal.await(),
                            weeklyReport = weeklyReport.await(),
                            monthlyReport = monthlyReport.await()
                        )
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            todayReadTime = snapshot.todayReadTime,
                            todayReadPages = snapshot.todayReadPages,
                            totalReadTime = snapshot.totalReadTime,
                            totalReadPages = snapshot.totalReadPages,
                            totalBooks = snapshot.summary.totalBooks,
                            currentStreak = snapshot.summary.currentStreak,
                            longestStreak = snapshot.summary.longestStreak,
                            recentDailyStats = dailyStats,
                            weeklyGoalMinutes = snapshot.weeklyGoalMinutes,
                            monthlyGoalMinutes = snapshot.monthlyGoalMinutes,
                            weeklyReport = snapshot.weeklyReport,
                            monthlyReport = snapshot.monthlyReport
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "加载统计失败: ${e.localizedMessage ?: "未知错误"}")
                }
            }
        }
    }

    private data class StatsSnapshot(
        val todayReadTime: Long,
        val todayReadPages: Int,
        val totalReadTime: Long,
        val totalReadPages: Int,
        val summary: ReadingSummary,
        val weeklyGoalMinutes: Int,
        val monthlyGoalMinutes: Int,
        val weeklyReport: ReadingReport?,
        val monthlyReport: ReadingReport?
    )

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun refresh() {
        loadStats()
    }

    fun updateWeeklyGoal(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.updateWeeklyReadingGoal(minutes)
            refresh()
        }
    }

    fun updateMonthlyGoal(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.updateMonthlyReadingGoal(minutes)
            refresh()
        }
    }
}
