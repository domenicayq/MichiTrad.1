package com.example.mangalike

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView

class ModoInmersivo(
    private val web: WebView,
    private val capa: FrameLayout,
    private val prefs: SharedPreferences,
    private val opciones: () -> List<View>   // vistas que se ocultan
) {
    var activo = false
        private set

    @Volatile private var ultimoControl = 0L
    private val lado = (40 * web.resources.displayMetrics.density).toInt()
    private val burbuja = crearBurbuja()

    init {
        web.addJavascriptInterface(this, "AndroidUI")
        detectarToques()
    }

    // La página avisa cuando el toque fue en un enlace, botón o campo
    @JavascriptInterface
    fun control() { ultimoControl = SystemClock.uptimeMillis() }

    fun prepararPagina() = web.evaluateJavascript(DETECTOR, null)

    fun entrar() = cambiar(true)
    fun salir() = cambiar(false)

    private fun cambiar(nuevo: Boolean) {
        if (activo == nuevo) return
        activo = nuevo
        opciones().forEach { it.visibility = if (nuevo) View.GONE else View.VISIBLE }
        burbuja.visibility = if (nuevo) View.VISIBLE else View.GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun detectarToques() {
        val gestos = GestureDetector(web.context, object : GestureDetector.SimpleOnGestureListener() {
            // Solo un toque simple: no deslizar, zoom, doble toque ni mantener
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val inicio = e.downTime
                val tipo = web.hitTestResult.type
                val enlace = tipo == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                        tipo == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                        tipo == WebView.HitTestResult.EDIT_TEXT_TYPE
                web.postDelayed({
                    if (!enlace && ultimoControl < inicio && web.isShown) entrar()
                }, 100)
                return false
            }
        })
        web.setOnTouchListener { _, e -> gestos.onTouchEvent(e); false }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun crearBurbuja(): View {
        val boton = TextView(web.context).apply {
            text = "☰"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            contentDescription = "Mostrar opciones"
            elevation = lado / 4f
            visibility = View.GONE
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor(Estilos.ACENTO), Color.parseColor(Estilos.CIAN))
            ).apply { shape = GradientDrawable.OVAL }
            setOnClickListener { salir() }
        }
        capa.addView(boton, FrameLayout.LayoutParams(lado, lado))

        // La posición se guarda como proporción (0 a 1) del espacio libre
        capa.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            boton.post {
                boton.x = prefs.getFloat("burbujaX", 1f) * (capa.width - lado)
                boton.y = prefs.getFloat("burbujaY", 0.7f) * (capa.height - lado)
            }
        }

        val umbral = ViewConfiguration.get(web.context).scaledTouchSlop
        var dedoX = 0f
        var dedoY = 0f
        var inicioX = 0f
        var inicioY = 0f
        var arrastrando = false
        boton.setOnTouchListener { v, e ->
            val maxX = (capa.width - v.width).coerceAtLeast(1).toFloat()
            val maxY = (capa.height - v.height).coerceAtLeast(1).toFloat()
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dedoX = e.rawX; dedoY = e.rawY
                    inicioX = v.x; inicioY = v.y
                    arrastrando = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - dedoX
                    val dy = e.rawY - dedoY
                    if (Math.hypot(dx.toDouble(), dy.toDouble()) > umbral) arrastrando = true
                    if (arrastrando) {
                        v.x = (inicioX + dx).coerceIn(0f, maxX)
                        v.y = (inicioY + dy).coerceIn(0f, maxY)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (arrastrando) {
                        prefs.edit()
                            .putFloat("burbujaX", v.x / maxX)
                            .putFloat("burbujaY", v.y / maxY)
                            .apply()
                    } else {
                        v.performClick()
                    }
                }
            }
            true
        }
        return boton
    }

    private companion object {
        // Escucha los clics de la web y avisa si fueron sobre un control
        const val DETECTOR = """
(function () {
  if (window.__mtUi) return;
  window.__mtUi = true;
  document.addEventListener('click', function (e) {
    var t = e.target;
    if (!t || !t.closest) return;
    var control = t.closest('a,button,input,select,textarea,label,summary,video,[role=button],[onclick]');
    var r = t.getBoundingClientRect();
    var pequeno = r.width * r.height < innerWidth * innerHeight * 0.25;
    if (control || (pequeno && getComputedStyle(t).cursor === 'pointer')) AndroidUI.control();
  }, true);
})();
"""
    }
}