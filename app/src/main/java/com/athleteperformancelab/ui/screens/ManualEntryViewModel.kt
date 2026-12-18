package com.athleteperformancelab.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.athleteperformancelab.data.local.dao.TrainingSessionDao
import com.athleteperformancelab.data.local.entity.TrainingSession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ManualEntryViewModel @Inject constructor(
    private val sessionDao: TrainingSessionDao
) : ViewModel() {

    fun save(session: TrainingSession, onDone: () -> Unit) {
        viewModelScope.launch {
            sessionDao.insert(session)
            onDone()
        }
    }
}
