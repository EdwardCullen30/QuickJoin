package com.quickjoin

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.quickjoin.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private val ocrProcessor = OcrProcessor()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showCameraPreview()
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show()
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            handlePickedImage(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupClickListeners()
        showLaunchScreen()
    }

    private fun setupClickListeners() {
        binding.btnScanMeeting.setOnClickListener {
            checkCameraPermissionAndStart()
        }

        binding.btnUploadImage.setOnClickListener {
            launchPhotoPicker()
        }

        binding.btnCapture.setOnClickListener {
            captureImage()
        }

        binding.btnJoinNow.setOnClickListener {
            joinMeeting()
        }

        binding.btnRetry.setOnClickListener {
            showCameraPreview()
        }

        binding.btnBack.setOnClickListener {
            showLaunchScreen()
        }
    }

    private fun launchPhotoPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun handlePickedImage(uri: Uri) {
        showLoading(true)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bitmap = loadBitmapFromUri(uri)
                if (bitmap != null) {
                    withContext(Dispatchers.Main) {
                        processOcr(bitmap)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        showLoading(false)
                        Toast.makeText(
                            this@MainActivity,
                            "Failed to load image",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showLoading(false)
                    Toast.makeText(
                        this@MainActivity,
                        "Error loading image: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun loadBitmapFromUri(uri: Uri): Bitmap? {
        return try {
            val inputStream = contentResolver.openInputStream(uri) ?: return null
            val bitmap = BitmapFactory.decodeStream(inputStream)
            inputStream.close()

            // Handle EXIF rotation
            val rotatedBitmap = rotateImageIfRequired(uri, bitmap)
            rotatedBitmap
        } catch (e: IOException) {
            null
        }
    }

    private fun rotateImageIfRequired(uri: Uri, bitmap: Bitmap): Bitmap {
        val inputStream = contentResolver.openInputStream(uri) ?: return bitmap
        return try {
            val exif = ExifInterface(inputStream)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            inputStream.close()

            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> return bitmap
            }

            val matrix = Matrix()
            matrix.postRotate(rotationDegrees)
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }

    private fun showLaunchScreen() {
        binding.launchScreen.visibility = View.VISIBLE
        binding.cameraContainer.visibility = View.GONE
        binding.resultCard.visibility = View.GONE
        binding.loadingOverlay.visibility = View.GONE
    }

    private fun showCameraPreview() {
        binding.launchScreen.visibility = View.GONE
        binding.cameraContainer.visibility = View.VISIBLE
        binding.resultCard.visibility = View.GONE
        binding.loadingOverlay.visibility = View.GONE
    }

    private fun showResultCard(credentials: MeetingCredentials) {
        binding.launchScreen.visibility = View.GONE
        binding.cameraContainer.visibility = View.GONE
        binding.resultCard.visibility = View.VISIBLE
        binding.loadingOverlay.visibility = View.GONE

        binding.etMeetingId.setText(credentials.meetingId ?: "")
        binding.etPasscode.setText(credentials.passcode ?: "")

        // Validate and show warnings
        val warnings = mutableListOf<String>()

        val meetingId = credentials.meetingId
        if (meetingId == null) {
            warnings.add("Could not detect Meeting ID")
        } else if (meetingId.length < OcrProcessor.MEETING_ID_MIN_LENGTH) {
            warnings.add("Meeting ID seems too short (${meetingId.length} digits, expected ${OcrProcessor.MEETING_ID_MIN_LENGTH}-${OcrProcessor.MEETING_ID_MAX_LENGTH})")
        } else if (meetingId.length > OcrProcessor.MEETING_ID_MAX_LENGTH) {
            warnings.add("Meeting ID seems too long (${meetingId.length} digits, expected ${OcrProcessor.MEETING_ID_MIN_LENGTH}-${OcrProcessor.MEETING_ID_MAX_LENGTH})")
        }

        val passcode = credentials.passcode
        if (passcode == null) {
            warnings.add("Could not detect Passcode")
        } else if (passcode.length < OcrProcessor.PASSCODE_MIN_LENGTH) {
            warnings.add("Passcode seems too short (${passcode.length} chars, expected ${OcrProcessor.PASSCODE_MIN_LENGTH}+)")
        }

        if (warnings.isNotEmpty()) {
            binding.tvWarning.text = warnings.joinToString("\n")
            binding.tvWarning.visibility = View.VISIBLE
        } else {
            binding.tvWarning.visibility = View.GONE
        }
    }

    // Overload for backward compatibility with manual entry
    private fun showResultCard(meetingId: String?, passcode: String?) {
        showResultCard(MeetingCredentials(meetingId, passcode))
    }

    private fun showLoading(show: Boolean) {
        binding.loadingOverlay.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun checkCameraPermissionAndStart() {
        when {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED -> {
                showCameraPreview()
                startCamera()
            }
            else -> {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder()
                .build()
                .also {
                    it.setSurfaceProvider(binding.previewView.surfaceProvider)
                }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture
                )
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to start camera", Toast.LENGTH_SHORT).show()
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun captureImage() {
        val imageCapture = imageCapture ?: return

        showLoading(true)

        imageCapture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToBitmap(image)
                    image.close()

                    if (bitmap != null) {
                        processOcr(bitmap)
                    } else {
                        showLoading(false)
                        Toast.makeText(
                            this@MainActivity,
                            "Failed to capture image",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    showLoading(false)
                    Toast.makeText(
                        this@MainActivity,
                        "Capture failed: ${exception.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        val buffer: ByteBuffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null

        // Rotate bitmap according to image rotation
        val rotationDegrees = image.imageInfo.rotationDegrees
        return if (rotationDegrees != 0) {
            val matrix = Matrix()
            matrix.postRotate(rotationDegrees.toFloat())
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } else {
            bitmap
        }
    }

    private fun processOcr(bitmap: Bitmap) {
        lifecycleScope.launch {
            try {
                val credentials = ocrProcessor.processImage(bitmap)
                withContext(Dispatchers.Main) {
                    showResultCard(credentials)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showLoading(false)
                    Toast.makeText(
                        this@MainActivity,
                        "OCR failed: ${e.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                    // Show result card with empty fields for manual entry
                    showResultCard(MeetingCredentials(null, null))
                }
            }
        }
    }

    private fun joinMeeting() {
        val meetingId = binding.etMeetingId.text.toString().trim()
        val passcode = binding.etPasscode.text.toString().trim()

        // Validate Meeting ID
        if (meetingId.isEmpty()) {
            binding.etMeetingId.error = "Meeting ID required"
            return
        }
        if (meetingId.length < OcrProcessor.MEETING_ID_MIN_LENGTH) {
            binding.etMeetingId.error = "Meeting ID too short (need ${OcrProcessor.MEETING_ID_MIN_LENGTH}+ digits)"
            return
        }
        if (meetingId.length > OcrProcessor.MEETING_ID_MAX_LENGTH) {
            binding.etMeetingId.error = "Meeting ID too long (max ${OcrProcessor.MEETING_ID_MAX_LENGTH} digits)"
            return
        }

        // Validate Passcode
        if (passcode.isEmpty()) {
            binding.etPasscode.error = "Passcode required"
            return
        }
        if (passcode.length < OcrProcessor.PASSCODE_MIN_LENGTH) {
            binding.etPasscode.error = "Passcode too short (need ${OcrProcessor.PASSCODE_MIN_LENGTH}+ characters)"
            return
        }

        TeamsLauncher.launchTeamsMeeting(this, meetingId, passcode)
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        ocrProcessor.close()
    }
}
