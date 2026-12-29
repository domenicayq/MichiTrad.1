package com.example.mangalike

import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Traductor(private val web: WebView, private val prefs: SharedPreferences) {

    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val traductor = Translation.getClient(
        TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.SPANISH)
            .build()
    )
    private val agente = web.settings.userAgentString
    @Volatile private var generacion = 0

    init {
        web.addJavascriptInterface(this, "AndroidMT")
    }

    fun iniciar() {
        val adelante = prefs.getInt("paginas", 1) + 1
        val escala = listOf(0.85, 1.0, 1.2)[prefs.getInt("fuente", 1)]
        val pausa = !prefs.getBoolean("auto", true)
        web.evaluateJavascript("$SCRIPT($generacion, $adelante, $escala, $pausa);", null)
    }

    fun nuevaPagina() {
        generacion++
        web.evaluateJavascript("window.__mt && __mt.limpiar($generacion);", null)
    }

    fun alternar() = web.evaluateJavascript("window.__mt && __mt.alternar();", null)
    fun pausar() = web.evaluateJavascript("window.__mt && __mt.pausar();", null)

    fun aplicarEscala() {
        val escala = when (prefs.getInt("fuente", 1)) {
            0 -> 0.85f
            2 -> 1.25f
            else -> 1.0f
        }
        web.evaluateJavascript(
            "window.__mt && window.__mt.cambiarEscala($escala);",
            null
        )
    }

    fun aplicarAuto() {
        val auto = prefs.getBoolean("auto", true)
        web.evaluateJavascript(
            "window.__mt && window.__mt.setAuto($auto);",
            null
        )
    }

    @JavascriptInterface
    fun imagen(gen: Int, id: Int, datos: String, url: String, pagina: String) {
        try {
            val bytes = if (datos.isNotEmpty()) {
                Base64.decode(datos.substringAfter(","), Base64.DEFAULT)
            } else {
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 15000
                    c.readTimeout = 15000
                    c.setRequestProperty("User-Agent", agente)
                    c.setRequestProperty("Referer", pagina)
                    CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
                    c.inputStream.use { it.readBytes() }
                } finally {
                    c.disconnect()
                }
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return fallar(gen, id, "No se pudo leer la imagen")

            traductor.downloadModelIfNeeded()
                .addOnFailureListener { fallar(gen, id, "No se descargó el idioma") }
                .addOnSuccessListener {
                    if (gen != generacion) return@addOnSuccessListener
                    ocr.process(InputImage.fromBitmap(bmp, 0))
                        .addOnFailureListener { fallar(gen, id, "Falló la lectura") }
                        .addOnSuccessListener { traducir(gen, id, it, bmp.width, bmp.height) }
                }
        } catch (e: Exception) {
            Log.e("Traductor", "Error al procesar la imagen", e)
            fallar(gen, id, "No se pudo descargar la imagen")
        }
    }

    private fun traducir(gen: Int, id: Int, resultado: Text, ancho: Int, alto: Int) {
        val lineas = resultado.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
        val altos = lineas.map { it.boundingBox!!.height() }.sorted()
        val normal = altos.getOrElse(altos.size / 2) { 0 }

        val globos = agrupar(lineas).map { grupo ->
            grupo.sortedWith(compareBy({ it.boundingBox!!.top }, { it.boundingBox!!.left }))
        }.filter { esTexto(unir(it)) && !esSonido(unir(it), it, normal) }
        val tareas = globos.map {
            val leido = unir(it).replace(Regex("(?<=[A-Za-z])0|0(?=[A-Za-z])"), "o")
            Log.d("Traductor", "OCR leyó: $leido")
            traductor.translate(leido.lowercase())
        }
        Tasks.whenAllComplete(tareas).addOnCompleteListener {
            val lista = JSONArray()
            globos.forEachIndexed { i, grupo ->
                if (!tareas[i].isSuccessful) return@forEachIndexed
                val original = unir(grupo).trim().lowercase()
                val traducido = tareas[i].result.trim()
                if (traducido.lowercase() == original) return@forEachIndexed
                val caja = Rect(grupo[0].boundingBox!!)
                grupo.forEach { caja.union(it.boundingBox!!) }
                val altoLinea = grupo.map { it.boundingBox!!.height() }.average()
                val margen = (altoLinea * 0.15).toInt()
                caja.inset(-margen, -margen)
                caja.intersect(0, 0, ancho, alto)
                lista.put(
                    JSONObject()
                        .put("x", caja.left.toDouble() / ancho)
                        .put("y", caja.top.toDouble() / alto)
                        .put("w", caja.width().toDouble() / ancho)
                        .put("h", caja.height().toDouble() / alto)
                        .put("l", altoLinea / alto)
                        .put("t", tareas[i].result.replaceFirstChar { it.uppercase() })
                )
            }
            pintar(gen, id, lista)
        }
    }

    private fun agrupar(lineas: List<Text.Line>): List<List<Text.Line>> {
        val grupos = mutableListOf<List<Text.Line>>()
        for (linea in lineas) {
            val vecinos = grupos.filter { g ->
                g.any { cerca(it.boundingBox!!, linea.boundingBox!!) }
            }
            val nuevo = vecinos.flatten() + linea
            grupos.removeAll(vecinos)
            grupos.add(nuevo)
        }
        return grupos
    }

    private fun cerca(a: Rect, b: Rect): Boolean {
        val alto = minOf(a.height(), b.height())
        val cruceX = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val huecoY = maxOf(a.top, b.top) - minOf(a.bottom, b.bottom)
        return (cruceX > 0 && huecoY < alto * 0.9) ||
                (huecoY < 0 && -cruceX < alto * 0.5)
    }

    private fun unir(grupo: List<Text.Line>) = grupo.fold("") { total, linea ->
        when {
            total.isEmpty() -> linea.text
            total.endsWith("-") -> total.dropLast(1) + linea.text
            else -> "$total ${linea.text}"
        }
    }

    private fun esTexto(t: String) =
        t.count { it.isLetter() } >= 2 && t.lowercase().any { it in "aeiouy" }

    private fun esSonido(t: String, grupo: List<Text.Line>, normal: Int): Boolean {
        val limpio = t.trim().uppercase().replace(Regex("[^A-Z]"), "")
        if (limpio in ONOMATOPEYAS) return true
        if (Regex("(.)\\1{2,}").containsMatchIn(limpio)) return true

        val visibles = t.filter { !it.isWhitespace() && it !in ".,!?…-'\"" }
        val rarezas = visibles.count { !it.isLetter() }
        val gigante = !t.trim().contains(' ') &&
                grupo[0].boundingBox!!.height() > normal * 1.6
        return rarezas > visibles.length * 0.4 || gigante
    }

    private fun fallar(gen: Int, id: Int, mensaje: String) {
        web.post {
            if (gen != generacion) return@post
            Toast.makeText(web.context, mensaje, Toast.LENGTH_SHORT).show()
            pintar(gen, id, JSONArray())
        }
    }

    private fun pintar(gen: Int, id: Int, lista: JSONArray) {
        web.post { web.evaluateJavascript("window.__mt && __mt.pintar($gen, $id, $lista);", null) }
    }

    companion object {
        private val ONOMATOPEYAS = setOf(
            "CLANG", "CLANK", "CRACK", "CRASH", "BOOM", "BANG", "POW", "BAM",
            "WHOOSH", "SWOOSH", "SWISH","PANT", "SLASH", "STAB", "THUD", "THUMP",
            "SLAM", "SNAP", "POP", "SPLASH", "DRIP", "STEP", "TAP", "KNOCK",
            "RING", "BEEP", "BUZZ", "CLICK", "CLACK", "GRRR", "ROAR", "GROWL",
            "HISS", "SIGH", "GASP", "GULP", "HUFF", "PUFF", "SNIFF", "SOB",
            "HAHA", "HEHE", "KUKUKU", "RUSTLE", "CREAK","SLUMP", "SCREECH", "SHATTER",
            "SMASH", "CRUNCH", "SQUISH", "SPLAT","THROP","DING","FWOOSH" ,"ZAP", "FZZT"
        )
        private const val SCRIPT = """
            
(function (gen, adelante, escala, pausado) {
  if (window.__mt) return;
  var ocupado = false, visible = true, n = 0, imagenes = {}, espera = null;

  function sirve(img) {
    return img.isConnected && img.offsetWidth > 0 &&
      getComputedStyle(img).visibility !== 'hidden';
  }

  function sincronizar() {
    document.querySelectorAll('.mt-parche').forEach(function (d) {
      var img = d.mtImg;
      if (!sirve(img) || img.src !== d.getAttribute('data-mt-src')) {
        d.remove();
        delete img.mtSrc;
      }
    });
  }

  function revisar() {
    sincronizar();
    if (ocupado || pausado) return;
    var lista = document.images;
    for (var i = 0; i < lista.length; i++) {
      var img = lista[i], r = img.getBoundingClientRect();
      if (!img.complete || img.naturalWidth < 400 || r.width < 150 || !sirve(img)) continue;
      if (r.bottom < 0 || r.top > innerHeight * (1 + adelante)) continue;
      if (img.mtSrc === img.src) continue;
      img.mtSrc = img.src;
      ocupado = true;
      var id = ++n, datos = '';
      imagenes[id] = { img: img, src: img.src };
      try {
        var c = document.createElement('canvas');
        var k = Math.min(1, 1600 / img.naturalWidth);
        c.width = img.naturalWidth * k; c.height = img.naturalHeight * k;
        var ctx = c.getContext('2d');
        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = 'high';
        ctx.drawImage(img, 0, 0, c.width, c.height);
        datos = c.toDataURL('image/jpeg', 0.95);
      } catch (e) {}
      AndroidMT.imagen(gen, id, datos, img.src, location.href);
      return;
    }
  }

  window.__mt = {
    pintar: function (g, id, bloques) {
      if (g !== gen) return;
      var pedido = imagenes[id];
      if (!pedido) return;
      delete imagenes[id];
      ocupado = false;
      var img = pedido.img;
      if (!sirve(img) || img.src !== pedido.src) { delete img.mtSrc; return; }
      var p = img.parentElement;
      if (getComputedStyle(p).position === 'static') p.style.position = 'relative';
      p.style.overflow = 'hidden';
      bloques.forEach(function (b) {
        var bx = Math.max(0, Math.min(0.98, b.x));
        var by = Math.max(0, Math.min(0.98, b.y));
        var bw = Math.max(0.01, Math.min(1 - bx, b.w));
        var bh = Math.max(0.01, Math.min(1 - by, b.h));

        var d = document.createElement('div');
        var s = document.createElement('span');
        d.className = 'mt-parche';
        d.mtImg = img;
        d.setAttribute('data-mt-src', img.src);
d.style.cssText = 'position:absolute;z-index:1;display:flex;align-items:center;' +          'background:#fff;border-radius:12px;pointer-events:none;padding:2px;' +
          'box-sizing:border-box;overflow:hidden;' +
          'left:' + (img.offsetLeft + bx * img.offsetWidth) + 'px;' +
          'top:' + (img.offsetTop + by * img.offsetHeight) + 'px;' +
          'width:' + (bw * img.offsetWidth) + 'px;' +
          'height:' + (bh * img.offsetHeight) + 'px;';
        s.textContent = b.t;
        s.style.cssText = 'display:block;width:100%;min-width:0;text-align:center;color:#000;' +
          'line-height:1.1;letter-spacing:normal;' +
          'font-family:"Comic Sans MS","Comic Neue",casual,sans-serif;';
        d.style.visibility = visible ? 'visible' : 'hidden';
        d.appendChild(s);
        p.appendChild(d);

        var letra = Math.min(22, Math.max(8, b.l * img.offsetHeight)) * escala;
        s.style.fontSize = letra + 'px';
        while (letra > 6 && (s.offsetHeight > d.clientHeight - 4 || s.scrollWidth > s.clientWidth)) {
          letra -= 0.5;
          s.style.fontSize = letra + 'px';
        }
      });
    },
    limpiar: function (g) {
      gen = g;
      ocupado = false;
      imagenes = {};
      document.querySelectorAll('.mt-parche').forEach(function (d) { d.remove(); });
      for (var i = 0; i < document.images.length; i++) delete document.images[i].mtSrc;
    },
    alternar: function () {
      visible = !visible;
      document.querySelectorAll('.mt-parche').forEach(function (d) {
        d.style.visibility = visible ? 'visible' : 'hidden';
      });
    },
pausar: function () {
      pausado = !pausado;
      if (pausado) {
        visible = false;
        document.querySelectorAll('.mt-parche').forEach(function (d) {
          d.style.visibility = 'hidden';
        });
      } else {
        visible = true;
        document.querySelectorAll('.mt-parche').forEach(function (d) {
          d.style.visibility = 'visible';
        });
      }
    },
    setAuto: function (activo) {
      pausado = !activo;
      visible = activo;
      document.querySelectorAll('.mt-parche').forEach(function (d) {
        d.style.visibility = activo ? 'visible' : 'hidden';
      });
    },
    cambiarEscala: function (nuevaEscala) {
      var factor = nuevaEscala / escala;
      escala = nuevaEscala;
      document.querySelectorAll('.mt-parche span').forEach(function (s) {
        var actual = parseFloat(s.style.fontSize) || 12;
        s.style.fontSize = Math.max(7, Math.min(26, actual * factor)) + 'px';
      });
    }  };

  new MutationObserver(function () {
    if (espera) return;
    espera = setTimeout(function () { espera = null; sincronizar(); }, 50);
  }).observe(document.documentElement, {
    subtree: true, childList: true, attributes: true,
    attributeFilter: ['src', 'style', 'class', 'hidden']
  });

  setInterval(revisar, 400);
})"""
    }
}