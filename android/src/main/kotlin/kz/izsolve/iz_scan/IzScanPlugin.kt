package kz.izsolve.iz_scan

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Parcelable
import android.util.Log
import com.getbouncer.cardscan.ui.CardScanActivity
import com.getbouncer.cardscan.ui.CardScanSheet
import com.getbouncer.cardscan.ui.CardScanSheetResult
import com.getbouncer.cardscan.ui.ScannedCard
import io.flutter.embedding.engine.plugins.FlutterPlugin
import io.flutter.embedding.engine.plugins.activity.ActivityAware
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding
import io.flutter.plugin.common.BinaryMessenger
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.MethodChannel.MethodCallHandler
import io.flutter.plugin.common.MethodChannel.Result
import io.flutter.plugin.common.PluginRegistry

class IzScanPlugin: FlutterPlugin, ActivityAware, MethodCallHandler, PluginRegistry.ActivityResultListener {

  private lateinit var channel : MethodChannel
  private lateinit var context: Context
  private lateinit var activity: Activity
  private lateinit var binaryMessenger: BinaryMessenger
  private var cardScanPrepared: Boolean = false

  private val CHANNEL = "iz_scan"
  private val CARD_SCAN_REQUEST_CODE = 21521
  private val INTENT_PARAM_REQUEST = "request"
  private val INTENT_PARAM_RESULT = "result"
  private val API_KEY = "qOJ_fF-WLDMbG05iBq5wvwiTNTmM2qIn"

  override fun onAttachedToEngine(flutterPluginBinding: FlutterPlugin.FlutterPluginBinding) {
    Log.d("card_scan", "onAttachedToEngine  method")
    channel = MethodChannel(flutterPluginBinding.binaryMessenger, CHANNEL)
    channel.setMethodCallHandler(this)
    binaryMessenger = flutterPluginBinding.binaryMessenger
    context = flutterPluginBinding.applicationContext
  }

  override fun onDetachedFromEngine(binding: FlutterPlugin.FlutterPluginBinding) {
    channel.setMethodCallHandler(null)
  }

  override fun onAttachedToActivity(binding: ActivityPluginBinding) {
    activity = binding.activity
    binding.addActivityResultListener(this)
    cardScanPrepared = false
  }

  override fun onDetachedFromActivityForConfigChanges() {
  }

  override fun onReattachedToActivityForConfigChanges(binding: ActivityPluginBinding) {
    activity = binding.activity
    binding.addActivityResultListener(this)
    cardScanPrepared = false
  }

  override fun onDetachedFromActivity() {
//    binding.removeActivityResultListener(this)
  }

  override fun onMethodCall(call: MethodCall, result: Result) {
    when (call.method) {
      "configureCardScan" -> {
        result.success(null)
      }
      "startCardScan" -> {
        Log.d("card_scan", "startCardScan  method")
        startCardScan()
        result.success(null)
      }
      else -> {
        result.notImplemented()
      }
    }
  }

  private fun startCardScan() {
    if (!cardScanPrepared) {
      CardScanSheet.prepareScan(
        context = context,
        apiKey = API_KEY,
        initializeNameAndExpiryExtraction = true
      ) {
        cardScanPrepared = true
        activity.runOnUiThread { launchCardScanActivity() }
      }
    } else {
      activity.runOnUiThread { launchCardScanActivity() }
    }
  }

  private fun launchCardScanActivity() {
    val intent = Intent(activity, CardScanActivity::class.java)
    val params = buildCardScanSheetParams(
      apiKey = API_KEY,
      enableEnterManually = false,
      enableNameExtraction = true,
      enableExpiryExtraction = true
    )

    if (params != null) {
      intent.putExtra(INTENT_PARAM_REQUEST, params)
    } else {
      Log.w("card_scan", "Unable to create CardScanSheetParams, proceeding with defaults.")
    }

    activity.startActivityForResult(intent, CARD_SCAN_REQUEST_CODE)
  }

  private fun buildCardScanSheetParams(
    apiKey: String,
    enableEnterManually: Boolean,
    enableNameExtraction: Boolean,
    enableExpiryExtraction: Boolean
  ): Parcelable? = try {
    val clazz = Class.forName("com.getbouncer.cardscan.ui.CardScanSheetParams")
    val constructor = clazz.getConstructor(
      String::class.java,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType,
      Boolean::class.javaPrimitiveType
    )
    constructor.newInstance(
      apiKey,
      enableEnterManually,
      enableNameExtraction,
      enableExpiryExtraction
    ) as Parcelable
  } catch (t: Throwable) {
    Log.e("card_scan", "Unable to construct CardScanSheetParams via reflection.", t)
    null
  }

  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
    if (requestCode != CARD_SCAN_REQUEST_CODE) {
      return false
    }

    val scanResult = extractCardScanResult(data)
    if (scanResult == null) {
      Log.w("card_scan", "Card scan returned without data.")
      return true
    }

    when (scanResult) {
      is CardScanSheetResult.Completed -> handleScanCompleted(scanResult.scannedCard)
      is CardScanSheetResult.Canceled -> Log.d("card_scan", "Card scan canceled: ${scanResult.reason}")
      is CardScanSheetResult.Failed -> Log.e("card_scan", "Card scan failed", scanResult.error)
    }

    return true
  }

  private fun extractCardScanResult(intent: Intent?): CardScanSheetResult? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent?.getParcelableExtra(INTENT_PARAM_RESULT, CardScanSheetResult::class.java)
    } else {
      @Suppress("DEPRECATION")
      intent?.getParcelableExtra(INTENT_PARAM_RESULT)
    }
  }

  private fun handleScanCompleted(scannedCard: ScannedCard) {
    Log.d("card_scan", "cardScanned  method")
    val resultMap = mapOf(
      "number" to (scannedCard.pan ?: ""),
      "expiryMonth" to (scannedCard.expiryMonth ?: ""),
      "expiryDate" to (scannedCard.expiryYear ?: ""),
      "networkName" to (scannedCard.networkName ?: ""),
      "cardholderName" to (scannedCard.cardholderName ?: "")
    )

    Log.d("card_scan","resultMap: $resultMap")

    val methodCall = MethodCall("cardScanned", resultMap)
    sendMethodCall(CHANNEL, methodCall)
  }

  // Utility function to send a MethodCall
  private fun sendMethodCall(channel: String, methodCall: MethodCall) {
    Log.d("card_scan", "sendMethodCall  methodCall: ${methodCall.method}")
    MethodChannel(binaryMessenger, channel)
      .invokeMethod(methodCall.method, methodCall.arguments)
  }
}
