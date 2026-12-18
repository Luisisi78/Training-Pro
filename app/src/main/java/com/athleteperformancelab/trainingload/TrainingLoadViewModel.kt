package com.athleteperformancelab.trainingload

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class TrainingLoadViewModel @Inject constructor(
    repository: TrainingLoadRepository
) : ViewModel() {
    val dailyLoads: StateFlow<List<DailyLoadPoint>> =
        repository.observeDailyLoads(120)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
