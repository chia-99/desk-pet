package tw.deskpet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.io.File
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** 畫出寵物：內建螃蟹或使用者自己的圖片，懸浮視窗和設定頁預覽共用 */
object PetPainter {
    /** 寵物外框大小（px） */
    fun boxSize(cfg: PetConfig, density: Float): Pair<Int, Int> {
        val unit = cfg.size * density
        return if (cfg.useCustomImage) Pair((14 * unit).toInt(), (14 * unit).toInt())
        else Pair((CrabSprite.W * unit).toInt(), (CrabSprite.H * unit).toInt())
    }

    fun loadCustom(ctx: Context): Bitmap? {
        val f = File(ctx.filesDir, PetConfig.CUSTOM_FILE)
        return if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /**
     * @param t 秒數，用來做自訂圖片的彈跳動畫
     */
    fun draw(canvas: Canvas, cfg: PetConfig, custom: Bitmap?, pose: Pose, w: Float, h: Float, facing: Int, t: Float) {
        if (cfg.useCustomImage && custom != null) {
            drawCustom(canvas, custom, pose, w, h, facing, t)
        } else {
            val px = min(w / CrabSprite.W, h / CrabSprite.H)
            val left = (w - px * CrabSprite.W) / 2
            val top = h - px * CrabSprite.H
            CrabSprite.draw(canvas, pose, left, top, px, cfg.color, facing)
        }
    }

    private fun drawCustom(canvas: Canvas, bmp: Bitmap, pose: Pose, w: Float, h: Float, facing: Int, t: Float) {
        // 圖片等比例縮放後置底置中，再依姿勢做擠壓／彈跳
        val s = min(w / bmp.width, h / bmp.height) * 0.9f
        val bw = bmp.width * s
        val bh = bmp.height * s
        var sx = 1f; var sy = 1f; var dy = 0f; var rot = 0f
        when (pose) {
            Pose.WALK_A, Pose.WALK_B -> { dy = -kotlin.math.abs(sin(t * 2 * PI * 3).toFloat()) * h * 0.06f; rot = sin(t * 2 * PI * 3).toFloat() * 4f }
            Pose.IDLE_A, Pose.IDLE_B -> { val b = sin(t * 2 * PI * 0.8).toFloat(); sy = 1f + b * 0.03f; sx = 1f - b * 0.03f }
            Pose.SLEEP -> { sy = 0.88f + sin(t * 2 * PI * 0.4).toFloat() * 0.02f; sx = 1.06f }
            Pose.HAPPY -> { sy = 1.08f; sx = 0.94f; rot = sin(t * 2 * PI * 4).toFloat() * 8f }
        }
        canvas.save()
        canvas.translate(w / 2, h + dy)
        canvas.rotate(rot)
        canvas.scale(sx * (if (facing > 0) -1f else 1f), sy)   // 圖片預設朝左，往右走時翻面
        bmpPaint.alpha = if (pose == Pose.SLEEP) 220 else 255
        canvas.drawBitmap(bmp, null, RectF(-bw / 2, -bh, bw / 2, 0f), bmpPaint)
        canvas.restore()
    }
}
