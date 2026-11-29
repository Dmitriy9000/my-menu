package app.mymenu.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.mymenu.R
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.io.File

/**
 * Live barcode scanning, plus a shutter and a gallery picker for still photos. A still photo is
 * checked for a barcode first; without one it goes to meal recognition via [onMealPhoto].
 */
@Composable
fun ScanScreen(
    onBarcode: (String) -> Unit,
    onMealPhoto: (path: String) -> Unit,
    onBack: () -> Unit,
    vm: ScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val decoder = remember { BarcodeDecoder() }
    DisposableEffect(Unit) { onDispose { decoder.close() } }

    var hasCamera by remember {
        mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    LaunchedEffect(Unit) { if (!hasCamera) permission.launch(Manifest.permission.CAMERA) }

    // Live detection fires repeatedly; only the first result navigates.
    var handled by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    fun deliver(code: String) {
        if (!handled) {
            handled = true
            onBarcode(code)
        }
    }
    fun handlePhoto(file: File) {
        busy = true
        scope.launch {
            val code = runCatching { decoder.decode(InputImage.fromFilePath(context, Uri.fromFile(file))) }.getOrNull()
            if (code != null) {
                file.delete()
                busy = false
                deliver(code)
            } else {
                runCatching { vm.photos.shrink(file) }
                busy = false
                if (!handled) {
                    handled = true
                    onMealPhoto(file.absolutePath)
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            busy = true
            runCatching { vm.photos.import(uri) }
                .onSuccess(::handlePhoto)
                .onFailure { busy = false; message = R.string.scan_photo_failed }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS or CameraController.IMAGE_CAPTURE)
        }
    }
    DisposableEffect(hasCamera) {
        if (hasCamera) {
            val executor = ContextCompat.getMainExecutor(context)
            controller.setImageAnalysisAnalyzer(
                executor,
                MlKitAnalyzer(listOf(decoder.scanner), CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED, executor) { result ->
                    decoder.firstProductCode(result.getValue(decoder.scanner))?.let(::deliver)
                },
            )
            controller.bindToLifecycle(lifecycleOwner)
        }
        onDispose { controller.unbind() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCamera) {
            AndroidView(
                factory = { ctx -> PreviewView(ctx).apply { this.controller = controller } },
                modifier = Modifier.fillMaxSize(),
            )
            // Aiming frame.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(width = 280.dp, height = 160.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.scan_camera_needed), color = Color.White, textAlign = TextAlign.Center)
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) {
                    Text(stringResource(R.string.scan_grant_camera))
                }
            }
        }

        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(message ?: R.string.scan_hint),
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    enabled = !busy,
                    modifier = Modifier.size(56.dp),
                ) { Icon(Icons.Outlined.PhotoLibrary, stringResource(R.string.scan_from_gallery)) }

                // Shutter: a full-resolution still. Small barcodes read better; otherwise it's a meal photo.
                FilledIconButton(
                    onClick = {
                        busy = true
                        val file = vm.photos.newFile()
                        controller.takePicture(
                            ImageCapture.OutputFileOptions.Builder(file).build(),
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) = handlePhoto(file)

                                override fun onError(exception: ImageCaptureException) {
                                    busy = false
                                    message = R.string.scan_photo_failed
                                }
                            },
                        )
                    },
                    enabled = hasCamera && !busy,
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
                    modifier = Modifier.size(76.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(32.dp))
                }

                Box(Modifier.size(56.dp)) // balances the gallery button
            }
        }
    }
}
