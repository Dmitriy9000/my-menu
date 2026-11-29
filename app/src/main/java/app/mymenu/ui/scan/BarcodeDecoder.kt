package app.mymenu.ui.scan

import app.mymenu.domain.Barcodes
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** On-device barcode detection for retail codes and GS1 DataMatrix ("Честный знак"). */
class BarcodeDecoder : AutoCloseable {
    val scanner: BarcodeScanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_DATA_MATRIX)
            .build(),
    )

    /** The first detected value that is a product code, normalized for lookup. */
    fun firstProductCode(barcodes: List<Barcode>?): String? =
        barcodes.orEmpty().firstNotNullOfOrNull { it.rawValue?.let(Barcodes::normalize) }

    suspend fun decode(image: InputImage): String? = suspendCancellableCoroutine { cont ->
        scanner.process(image)
            .addOnSuccessListener { cont.resume(firstProductCode(it)) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    override fun close() = scanner.close()
}
