package app.mymenu.ui.scan

import androidx.lifecycle.ViewModel
import app.mymenu.data.photos.PhotoStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ScanViewModel @Inject constructor(val photos: PhotoStore) : ViewModel()
