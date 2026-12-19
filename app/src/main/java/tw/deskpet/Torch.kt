package tw.deskpet

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf

/** 手電筒：用相機閃光燈的手電筒模式，不需要相機權限 */
object Torch {
    val on = mutableStateOf(false)
    /** 打開的時間（給「開太久提醒」用） */
    var since = 0L; private set
    private var camId: String? = null
    private var registered = false

    private fun cm(ctx: Context) = ctx.getSystemService(CameraManager::class.java)

    private fun findCamera(ctx: Context): String? = camId ?: runCatching {
        val m = cm(ctx)
        m.cameraIdList.firstOrNull { id ->
            val c = m.getCameraCharacteristics(id)
            c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: m.cameraIdList.firstOrNull { cm(ctx).getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    }.getOrNull().also { camId = it }

    fun available(ctx: Context) = findCamera(ctx) != null

    /** 跟著系統狀態走（例如從快速設定關掉） */
    fun watch(ctx: Context) {
        if (registered) return
        registered = true
        runCatching {
            cm(ctx).registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (id == findCamera(ctx) && enabled != on.value) { on.value = enabled; if (enabled) since = System.currentTimeMillis() }
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    /** level：0 暗、1 中、2 亮（Android 13 以上才調得到亮度）。回傳是否成功 */
    fun set(ctx: Context, enable: Boolean, level: Int = 1): Boolean {
        val id = findCamera(ctx) ?: return false
        return runCatching {
            val m = cm(ctx)
            if (enable && Build.VERSION.SDK_INT >= 33) {
                val max = m.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (max > 1) {
                    val lv = when (level) { 0 -> (max / 4).coerceAtLeast(1); 1 -> (max / 2).coerceAtLeast(1); else -> max }
                    m.turnOnTorchWithStrengthLevel(id, lv)
                } else m.setTorchMode(id, true)
            } else m.setTorchMode(id, enable)
            on.value = enable
            if (enable) since = System.currentTimeMillis()
            true
        }.getOrDefault(false)
    }

    fun toggle(ctx: Context, level: Int): Boolean = set(ctx, !on.value, level)
}
