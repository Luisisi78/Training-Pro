package com.athleteperformancelab.fit

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FitImportViewModel @Inject constructor(
    private val importer: FitImporter
) : ViewModel() {

    private val _result = MutableStateFlow<FitImportResult?>(null)
    val result: StateFlow<FitImportResult?> = _result

    fun import(uri: Uri, name: String) {
        viewModelScope.launch {
            _result.value = importer.importFromUri(uri, name)
        }
    }
}
