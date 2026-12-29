package com.example.mangalike

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

private val FONDO = Color.parseColor(Estilos.FONDO)
private val TARJETA = Color.parseColor(Estilos.TARJETA)
private val BORDE = Color.parseColor(Estilos.BORDE)
private val AZUL = Color.parseColor(Estilos.ACENTO)
private val CIAN = Color.parseColor(Estilos.CIAN)
private val GRIS = Color.parseColor(Estilos.GRIS)
private val VERDE = Color.parseColor(Estilos.VERDE)
private const val ANCHO = -1
private const val AJUSTE = -2

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var traductor: Traductor
    private lateinit var nav: LinearLayout
    private lateinit var modoInmersivo: ModoInmersivo
    private lateinit var direccionLector: TextView
    private lateinit var barraUrl: View
    private lateinit var favoritos: LinearLayout
    private lateinit var historial: LinearLayout
    private lateinit var pantallas: List<View>
    private val iconos = mutableListOf<ImageView>()
    private val nombres = mutableListOf<TextView>()
    private val prefs by lazy { getSharedPreferences("MichiTrad", MODE_PRIVATE) }

    private var actual = 0
    private var enPausa = false
    private val pedidos = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT)
        )

        pantallas = listOf(crearInicio(), crearLector(), crearAjustes())
        val contenido = FrameLayout(this)
        pantallas.forEach { contenido.addView(it, FrameLayout.LayoutParams(ANCHO, ANCHO)) }

        // Barra inferior con borde superior sutil y efecto en botones
        nav = fila().apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61A1D26"))
                setStroke(dp(1), Color.parseColor("#2A2F3E"))
            }
            setPadding(0, dp(8), 0, dp(6))
            elevation = dp(12).toFloat()
        }
        listOf(
            R.drawable.home_24px to "Inicio",
            R.drawable.travel_explore_24px to "Navegar",
            R.drawable.settings_24px to "Ajustes"
        ).forEachIndexed { i, (iconoRes, nombre) ->
            val boton = columna().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { mostrar(i) }
                aplicarEfectoToque(this)
            }
            val arriba = ImageView(this).apply {
                setImageResource(iconoRes)
                setPadding(dp(16), dp(5), dp(16), dp(5))
            }
            val abajo = texto(nombre, 12f).apply { gravity = Gravity.CENTER }
            boton.addView(arriba, LinearLayout.LayoutParams(dp(60), dp(30)))
            boton.addView(abajo)
            iconos.add(arriba)
            nombres.add(abajo)
            nav.addView(boton, peso())
        }

        val raiz = columna()
        raiz.setBackgroundColor(FONDO)
        raiz.addView(contenido, LinearLayout.LayoutParams(ANCHO, 0, 1f))
        raiz.addView(nav)
        setContentView(raiz)

        ViewCompat.setOnApplyWindowInsetsListener(raiz) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    actual == 1 && webView.canGoBack() -> webView.goBack()
                    actual != 0 -> mostrar(0)
                    else -> finish()
                }
            }
        })
        mostrar(0)
    }

    private fun crearInicio(): View {
        val caja = columna().apply { setPadding(dp(16), dp(14), dp(16), dp(16)) }

        // 1. Logo de la esquina limpio (sin marco, borde ni elevación)
        val cabecera = fila().apply { gravity = Gravity.CENTER_VERTICAL }
        cabecera.addView(ImageView(this).apply {
            setImageResource(R.drawable.logo_inicio)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))

        val nombreApp = columna().apply { setPadding(dp(12), 0, 0, 0) }
        nombreApp.addView(titulo("MichiTrad").apply { textSize = 20f; setPadding(0, 0, 0, 0) })
        nombreApp.addView(texto("Navegador & Traductor", 12f, GRIS))
        cabecera.addView(nombreApp, peso())
        cabecera.addView(texto("⚙", 24f, GRIS).apply {
            setOnClickListener { mostrar(2) }
            aplicarEfectoToque(this)
        })
        caja.addView(cabecera)

        // Buscador con efecto "Glow" (doble capa degradada luminosa)
        val glowExterno = columna().apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#557C5CFF"), Color.parseColor("#5522D3EE"))
            ).apply { cornerRadius = dp(18).toFloat() }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            elevation = dp(10).toFloat()
        }
        val marco = columna().apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(AZUL, CIAN)
            ).apply { cornerRadius = dp(15).toFloat() }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        val interior = columna().apply {
            background = fondo(TARJETA)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val barra = fila().apply {
            gravity = Gravity.CENTER_VERTICAL
            background = fondo(FONDO, BORDE)
            setPadding(dp(12), dp(2), dp(12), dp(2))
        }
        val buscar = EditText(this).apply {
            hint = "Buscar o pegar enlace..."
            setSingleLine()
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(GRIS)
            background = null
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> abrir(text.toString()); true }
        }
        barra.addView(buscar, peso())

        // 4. Separador vertical sutil + "Pegar URL" limpio (como en la maqueta original)
        barra.addView(View(this).apply {
            setBackgroundColor(BORDE)
        }, LinearLayout.LayoutParams(dp(1), dp(22)).apply {
            marginStart = dp(8)
            marginEnd = dp(10)
        })
        barra.addView(texto("📋 Pegar URL", 13f).apply {
            setPadding(0, dp(8), 0, dp(8))
            aplicarEfectoToque(this)
            setOnClickListener {
                val portapapeles = getSystemService(android.content.ClipboardManager::class.java)
                val copiado = portapapeles.primaryClip?.getItemAt(0)?.text?.toString()
                if (copiado.isNullOrBlank()) avisar("No hay nada copiado")
                else { buscar.setText(copiado); abrir(copiado) }
            }
        })
        interior.addView(barra)

        val chips = fila()
        listOf("mangadex.org", "mangaplus.shueisha.co.jp").forEach { web ->
            chips.addView(texto("#$web", 11f, GRIS).apply {
                background = fondo(FONDO, BORDE)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                aplicarEfectoToque(this)
                setOnClickListener { abrir(web) }
            }, LinearLayout.LayoutParams(AJUSTE, AJUSTE).apply { marginEnd = dp(6) })
        }
        interior.addView(HorizontalScrollView(this).apply { addView(chips) }, margen(10))
        marco.addView(interior)
        glowExterno.addView(marco)
        caja.addView(glowExterno, margen())

        // 2. Gatitos del medio quietos (sin animación flotante)
        val contenedorHero = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setGradientType(GradientDrawable.RADIAL_GRADIENT)
                gradientRadius = dp(90).toFloat()
                colors = intArrayOf(Color.parseColor("#337C5CFF"), Color.TRANSPARENT)
            }
        }
        val imagenHero = ImageView(this).apply {
            setImageResource(R.drawable.logo_inicio) // Cambia a R.drawable.gatitos_inicio cuando agregues tu imagen
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        contenedorHero.addView(imagenHero, FrameLayout.LayoutParams(dp(140), dp(140), Gravity.CENTER))
        caja.addView(contenedorHero, LinearLayout.LayoutParams(ANCHO, dp(160)).apply { topMargin = dp(12) })

        caja.addView(titulo("¿Qué vas a leer hoy?").apply { textSize = Estilos.TAMANO_TITULO; gravity = Gravity.CENTER })
        caja.addView(texto("Entra a un sitio de manga y traducimos las páginas mientras lees.", 13f, GRIS)
            .apply { gravity = Gravity.CENTER })

        caja.addView(titulo("Sitios de manga"), margen())
        favoritos = columna()
        caja.addView(favoritos)
        pintarFavoritos()
        caja.addView(texto("+  Añadir tus favoritos", 13f).apply {
            background = fondo(TARJETA, BORDE)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            elevation = dp(4).toFloat()
            aplicarEfectoToque(this)
            setOnClickListener { agregarSitio("") }
        }, LinearLayout.LayoutParams(AJUSTE, AJUSTE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(12)
        })

        caja.addView(titulo("Últimas lecturas"), margen())
        historial = columna()
        caja.addView(historial)
        pintarHistorial()

        // Badge inferior estilo píldora con punto verde pulsante
        val badgeEstado = fila().apply {
            gravity = Gravity.CENTER
            background = fondo(TARJETA, BORDE)
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        val puntoVerde = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(VERDE)
            }
        }
        badgeEstado.addView(puntoVerde, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) })
        badgeEstado.addView(texto("Traducción michifus · Inglés → Español", 12f, GRIS))
        animarPulso(puntoVerde)

        caja.addView(badgeEstado, LinearLayout.LayoutParams(AJUSTE, AJUSTE).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(16)
        })
        return ScrollView(this).apply { addView(caja) }
    }

    // Logo guardado del sitio, o sus iniciales mientras no llega
    private fun logo(url: String, nombre: String): View {
        bajarIcono(url)
        val archivo = archivoIcono(url)
        if (!archivo.exists()) return cuadro(nombre.take(2).uppercase(), AZUL, 12f)
        return ImageView(this).apply {
            setImageBitmap(android.graphics.BitmapFactory.decodeFile(archivo.path))
        }
    }

    private fun archivoIcono(url: String) = java.io.File(
        filesDir, "icono_" + (Uri.parse(url).host ?: "web").removePrefix("www.") + ".png"
    )

    // Descarga el logo del sitio una vez y lo guarda (necesita internet)
    private fun bajarIcono(url: String) {
        val archivo = archivoIcono(url)
        val host = Uri.parse(url).host ?: return
        if (archivo.exists() || !pedidos.add(archivo.name)) return
        kotlin.concurrent.thread {
            try {
                val bytes = java.net.URL("https://www.google.com/s2/favicons?domain=$host&sz=128")
                    .openStream().use { it.readBytes() }
                archivo.writeBytes(bytes)
                runOnUiThread { pintarFavoritos(); pintarHistorial() }
            } catch (e: Exception) {
                android.util.Log.w("Iconos", "Sin icono para $host", e)
            }
        }
    }

    private fun leerSitios() = prefs.getString(
        "sitios",
        "MangaDex\thttps://mangadex.org\nMangaPlus\thttps://mangaplus.shueisha.co.jp"
    )!!.split("\n").filter { it.contains("\t") }

    private fun guardarSitios(lista: List<String>) {
        prefs.edit().putString("sitios", lista.joinToString("\n")).apply()
        pintarFavoritos()
    }

    private fun pintarFavoritos() {
        favoritos.removeAllViews()
        leerSitios().chunked(2).forEach { par ->
            val f = fila()
            for (i in 0 until 2) {
                val linea = par.getOrNull(i)
                val vista: View = if (linea == null) View(this) else {
                    val (nombre, url) = linea.split("\t", limit = 2)
                    fila().apply {
                        gravity = Gravity.CENTER_VERTICAL
                        background = fondo(TARJETA, BORDE)
                        elevation = dp(4).toFloat()
                        setPadding(dp(10), 0, dp(10), 0)
                        aplicarEfectoToque(this)
                        addView(logo(url, nombre), LinearLayout.LayoutParams(dp(30), dp(30)))
                        addView(texto(nombre, 13f).apply {
                            setSingleLine()
                            ellipsize = TextUtils.TruncateAt.END
                            setPadding(dp(10), 0, 0, 0)
                        }, peso())
                        setOnClickListener { abrir(url) }
                        setOnLongClickListener {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("¿Quitar $nombre?")
                                .setPositiveButton("Quitar") { _, _ -> guardarSitios(leerSitios() - linea) }
                                .setNegativeButton("Cancelar", null)
                                .show()
                            true
                        }
                    }
                }
                f.addView(vista, LinearLayout.LayoutParams(0, dp(52), 1f).apply {
                    if (i == 0) marginEnd = dp(10)
                })
            }
            favoritos.addView(f, margen(10))
        }
    }

    private fun agregarSitio(direccion: String) {
        val campos = columna().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val nombre = EditText(this).apply { hint = "Nombre"; setSingleLine() }
        val url = EditText(this).apply { hint = "URL"; setSingleLine(); setText(direccion) }
        campos.addView(nombre)
        campos.addView(url)
        AlertDialog.Builder(this)
            .setTitle("Agregar sitio")
            .setView(campos)
            .setPositiveButton("Guardar") { _, _ ->
                val n = nombre.text.toString().trim().replace("\t", " ")
                var u = url.text.toString().trim()
                if (n.isEmpty() || u.isEmpty()) {
                    avisar("Escribe el nombre y la URL")
                } else {
                    if (!u.startsWith("http")) u = "https://$u"
                    guardarSitios(leerSitios() + "$n\t$u")
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun crearLector(): View {
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    traductor.nuevaPagina()
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                    direccionLector.text = "🔒 $url"
                    traductor.nuevaPagina()
                }

                override fun onPageFinished(view: WebView, url: String) {
                    direccionLector.text = "🔒 $url"
                    guardarHistorial(view.title ?: url, url)
                    traductor.iniciar()
                    modoInmersivo.prepararPagina()
                }
            }
        }
        traductor = Traductor(webView, prefs)

        // Dirección web (oculta de forma compacta o visible al pulsar el estado)
        direccionLector = texto("🔒", 11f, GRIS).apply {
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), dp(2))
            visibility = View.GONE
        }

        // --- Barra superior del lector (igual a tu diseño) ---
        val arriba = columna().apply {
            setBackgroundColor(Color.parseColor("#E6161821"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(6).toFloat()
            setOnClickListener {
                direccionLector.visibility =
                    if (direccionLector.visibility == View.GONE) View.VISIBLE else View.GONE
            }
        }

        val filaEstado = fila().apply { gravity = Gravity.CENTER }
        val puntoEnVivo = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(VERDE)
            }
        }
        filaEstado.addView(puntoEnVivo, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) })
        filaEstado.addView(texto("Traducción Automática: Activa", 14f, VERDE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 0)
        })
        animarPulso(puntoEnVivo)

        val subtituloPrecarga = texto("Pre-cargando en segundo plano...", 12f, GRIS).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        }

        arriba.addView(filaEstado)
        arriba.addView(subtituloPrecarga)
        arriba.addView(direccionLector)
        barraUrl = arriba

        webView.setOnScrollChangeListener { _, _, y, _, anterior ->
            if (!modoInmersivo.activo) {
                if (y > anterior + 10) barraUrl.visibility = View.GONE
                if (y < anterior - 10) barraUrl.visibility = View.VISIBLE
            }
        }

        // --- Contenedor inferior flotante (píldora + panel Glassmorphism) ---
        val contenedorFlotante = columna().apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Píldora "Auto-traducido" centrada arriba de la barra
        val badgeAuto = texto("Auto-traducido", 12f, Color.parseColor("#E2E8F0")).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6222634"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#44FFFFFF"))
            }
            setPadding(dp(16), dp(5), dp(16), dp(5))
            elevation = dp(14).toFloat()
        }
        contenedorFlotante.addView(badgeAuto, LinearLayout.LayoutParams(AJUSTE, AJUSTE).apply {
            bottomMargin = -dp(10) // Se superpone suavemente sobre la tarjeta
        })

        // Barra flotante principal
        val flotante = fila().apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E01E2230"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#447C5CFF"))
            }
            setPadding(dp(18), dp(16), dp(16), dp(12))
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(12).toFloat()
        }

        // Izquierda: [ ES ] Original + subtítulo
        val bloqueOriginal = columna().apply {
            aplicarEfectoToque(this)
            setOnClickListener { traductor.alternar() }
            setOnLongClickListener {
                traductor.alternar()
                true
            }
        }
        bloqueOriginal.addView(texto("[ ES ] Original", 15f, Color.WHITE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 0)
        })
        bloqueOriginal.addView(texto("Mantener presionado para ver original", 11f, GRIS).apply {
            setPadding(0, dp(2), 0, 0)
        })
        flotante.addView(bloqueOriginal, peso())

        // Derecha: Pausa, A- y A+
        val nombresFuente = listOf("Pequeño", "Normal", "Grande")

        val btnPausa = ImageView(this).apply {
            setImageResource(R.drawable.pause_24px)
            setColorFilter(Color.WHITE)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(36))
            aplicarEfectoToque(this)
            setOnClickListener {
                enPausa = !enPausa
                traductor.pausar()
                setColorFilter(if (enPausa) CIAN else Color.WHITE)
                avisar(if (enPausa) "Traducción pausada" else "Traducción reanudada")
            }
        }
        val btnMenos = texto("A-", 15f, Color.WHITE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(8), dp(6))
            aplicarEfectoToque(this)
            setOnClickListener {
                val actualFuente = prefs.getInt("fuente", 1)
                if (actualFuente > 0) {
                    val nuevo = actualFuente - 1
                    prefs.edit().putInt("fuente", nuevo).apply()
                    traductor.aplicarEscala()
                    avisar("Tamaño de letra: ${nombresFuente[nuevo]}")
                } else {
                    avisar("Ya está en el tamaño más pequeño")
                }
            }
        }
        val btnMas = texto("A+", 15f, Color.WHITE).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(6), dp(6))
            aplicarEfectoToque(this)
            setOnClickListener {
                val actualFuente = prefs.getInt("fuente", 1)
                if (actualFuente < 2) {
                    val nuevo = actualFuente + 1
                    prefs.edit().putInt("fuente", nuevo).apply()
                    traductor.aplicarEscala()
                    avisar("Tamaño de letra: ${nombresFuente[nuevo]}")
                } else {
                    avisar("Ya está en el tamaño más grande")
                }
            }
        }

        flotante.addView(btnPausa)
        flotante.addView(btnMenos)
        flotante.addView(btnMas)

        contenedorFlotante.addView(flotante, LinearLayout.LayoutParams(ANCHO, AJUSTE))

        val capa = FrameLayout(this)
        capa.addView(webView, FrameLayout.LayoutParams(ANCHO, ANCHO))
        capa.addView(contenedorFlotante, FrameLayout.LayoutParams(ANCHO, AJUSTE, Gravity.BOTTOM).apply {
            setMargins(dp(14), 0, dp(14), dp(14))
        })

        modoInmersivo = ModoInmersivo(webView, capa, prefs) {
            listOf(arriba, contenedorFlotante, nav)
        }

        return columna().apply {
            addView(arriba)
            addView(capa, LinearLayout.LayoutParams(ANCHO, 0, 1f))
        }
    }

    private fun crearAjustes(): View {
        val caja = columna().apply { setPadding(dp(16), dp(16), dp(16), dp(24)) }
        caja.addView(titulo("Ajustes de Traducción").apply {
            textSize = 22f
            setPadding(0, 0, 0, dp(6))
        })

        // 1. Idioma de traducción
        caja.addView(tarjeta("🔤  Idioma de traducción").apply {
            val etiquetas = fila().apply { setPadding(0, dp(8), 0, dp(2)) }
            etiquetas.addView(texto("Origen", 12f, GRIS), peso())
            etiquetas.addView(View(context), LinearLayout.LayoutParams(dp(28), 0))
            etiquetas.addView(texto("Destino", 12f, GRIS), peso())
            addView(etiquetas)

            val selectores = fila().apply { gravity = Gravity.CENTER_VERTICAL }
            val cajaOrigen = texto("Inglés (Auto-detectar)", 13f).apply {
                background = fondo(FONDO, BORDE)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
            }
            val flecha = texto("→", 16f, GRIS).apply {
                gravity = Gravity.CENTER
                setPadding(dp(6), 0, dp(6), 0)
            }
            val cajaDestino = texto("Español (ES)  ▾", 13f).apply {
                background = fondo(FONDO, BORDE)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
            }
            selectores.addView(cajaOrigen, peso())
            selectores.addView(flecha)
            selectores.addView(cajaDestino, peso())
            addView(selectores)

            val filaAuto = fila().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }
            filaAuto.addView(texto("Traducción automática al cargar", 14f), peso())
            filaAuto.addView(SwitchCompat(context).apply {
                isChecked = prefs.getBoolean("auto", true)
                setOnCheckedChangeListener { _, v ->
                    prefs.edit().putBoolean("auto", v).apply()
                    traductor.aplicarAuto()
                }
            })
            addView(filaAuto)
        }, margen(12))

        // 2. Pre-carga de páginas (con slider de 1 a 3 págs)
        caja.addView(tarjeta("🕘  Pre-carga de páginas").apply {
            val barraPaginas = SeekBar(context).apply {
                max = 2 // 0 -> 1 pág, 1 -> 2 págs, 2 -> 3 págs
                progress = prefs.getInt("paginas", 1).coerceIn(0, 2)
                progressTintList = android.content.res.ColorStateList.valueOf(AZUL)
                thumbTintList = android.content.res.ColorStateList.valueOf(AZUL)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) prefs.edit().putInt("paginas", p).apply()
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            addView(barraPaginas, margen(8))

            val marcas = fila().apply { setPadding(0, dp(2), 0, dp(4)) }
            marcas.addView(texto("1 pág", 12f, GRIS))
            marcas.addView(texto("2 págs (Recomendado)", 12f, Color.WHITE).apply {
                gravity = Gravity.CENTER
            }, peso())
            marcas.addView(texto("3 págs", 12f, GRIS))
            addView(marcas)

            addView(texto("Analiza y traduce las siguientes páginas en segundo plano", 12f, GRIS))
        }, margen(12))

        // 3. Apariencia del texto (segmented control + switch fondo globo)
        caja.addView(tarjeta("Aa  Apariencia del texto").apply {
            addView(texto("Tamaño de Fuente", 12f, GRIS).apply {
                setPadding(0, dp(8), 0, dp(6))
            })
            val contenedorFuente = fila().apply {
                background = fondo(FONDO, BORDE)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            val nombresFuente = listOf("Pequeño", "Normal", "Grande")
            val botones = nombresFuente.map {
                texto(it, 13f).apply { gravity = Gravity.CENTER }
            }
            fun pintarFuente() = botones.forEachIndexed { i, b ->
                val activo = i == prefs.getInt("fuente", 1)
                b.background = if (activo) fondo(Color.parseColor("#3A3F52")) else null
                b.setTextColor(if (activo) Color.WHITE else GRIS)
                b.setPadding(0, dp(8), 0, dp(8))
            }
            botones.forEachIndexed { i, b ->
                aplicarEfectoToque(b)
                b.setOnClickListener {
                    prefs.edit().putInt("fuente", i).apply()
                    pintarFuente()
                    traductor.aplicarEscala()
                }
                contenedorFuente.addView(b, peso())
            }
            pintarFuente()
            addView(contenedorFuente)

            val filaGlobo = fila().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }
            filaGlobo.addView(texto("Fondo del globo automático (Blanco/Negro)", 13f), peso())
            filaGlobo.addView(SwitchCompat(context).apply {
                isChecked = prefs.getBoolean("fondo_auto", true)
                setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean("fondo_auto", v).apply() }
            })
            addView(filaGlobo)
        }, margen(12))

        // 4. Motor de traducción (Offline)
        caja.addView(tarjeta("🌐  Motor de traducción (Offline)").apply {
            addView(texto("Google ML Kit (Gratuito) • Paquete ES descargado (45 MB)", 12f, GRIS).apply {
                setPadding(0, dp(6), 0, 0)
            })
            aplicarEfectoToque(this)
            setOnClickListener { avisar("Motor offline: Google ML Kit activo") }
        }, margen(12))

        // 5. Modo de lectura
        caja.addView(tarjeta("📖  Modo de lectura").apply {
            val modos = listOf("Desplazamiento vertical (Webtoon)", "Página por página")
            val vistasModo = modos.map { texto(it, 13f) }
            fun pintarModos() = vistasModo.forEachIndexed { i, v ->
                val activo = i == prefs.getInt("modo_lectura", 0)
                v.setTextColor(if (activo) Color.WHITE else GRIS)
                v.typeface = if (activo) android.graphics.Typeface.DEFAULT_BOLD
                else android.graphics.Typeface.DEFAULT
                v.background = if (activo) fondo(Color.parseColor("#2A2F3E"), BORDE) else null
                v.setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            vistasModo.forEachIndexed { i, v ->
                aplicarEfectoToque(v)
                v.setOnClickListener { prefs.edit().putInt("modo_lectura", i).apply(); pintarModos() }
                addView(v, margen(8))
            }
            pintarModos()
        }, margen(12))

        return ScrollView(this).apply { addView(caja) }
    }
    private fun opciones(clave: String, lista: List<String>, inicial: Int): View {
        val grupo = fila()
        val botones = lista.map { texto(it, 13f).apply { gravity = Gravity.CENTER } }
        fun pintar() = botones.forEachIndexed { i, b ->
            val activo = i == prefs.getInt(clave, inicial)
            b.background = if (activo) {
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(AZUL, CIAN)).apply {
                    cornerRadius = dp(Estilos.REDONDEADO).toFloat()
                }
            } else {
                fondo(FONDO, BORDE)
            }
            b.setPadding(0, dp(8), 0, dp(8))
        }
        botones.forEachIndexed { i, b ->
            aplicarEfectoToque(b)
            b.setOnClickListener { prefs.edit().putInt(clave, i).apply(); pintar() }
            grupo.addView(b, peso().apply { marginEnd = dp(4) })
        }
        pintar()
        return grupo
    }

    // 3. Efecto activo en los botones inferiores (píldora con degradado suave y animación)
    private fun mostrar(indice: Int) {
        if (indice != 1 && ::modoInmersivo.isInitialized && modoInmersivo.activo) {
            modoInmersivo.salir()
        }
        actual = indice
        pantallas.forEachIndexed { i, v -> v.visibility = if (i == indice) View.VISIBLE else View.GONE }
        for (i in iconos.indices) {
            val activo = i == indice
            iconos[i].background = if (activo) {
                GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.parseColor("#447C5CFF"), Color.parseColor("#4422D3EE"))
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.parseColor("#667C5CFF"))
                }
            } else null
            iconos[i].setColorFilter(if (activo) CIAN else GRIS)
            nombres[i].setTextColor(if (activo) Color.WHITE else GRIS)
            if (activo) {
                iconos[i].scaleX = 0.85f
                iconos[i].scaleY = 0.85f
                iconos[i].animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }
        }
    }

    private fun abrir(entrada: String) {
        val t = entrada.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        webView.loadUrl(url)
        mostrar(1)
    }

    private fun leerHistorial() =
        prefs.getString("historial", "")!!.split("\n").filter { it.contains("\t") }

    private fun guardarHistorial(nombre: String, url: String) {
        val nuevo = nombre.replace("\t", " ").replace("\n", " ") + "\t" + url
        val lista = listOf(nuevo) + leerHistorial().filter { it.substringAfter("\t") != url }
        prefs.edit().putString("historial", lista.take(4).joinToString("\n")).apply()
        pintarHistorial()
    }

    private fun pintarHistorial() {
        historial.removeAllViews()
        leerHistorial().forEach { linea ->
            val nombre = linea.substringBefore("\t")
            val url = linea.substringAfter("\t")
            val item = fila().apply {
                gravity = Gravity.CENTER_VERTICAL
                background = fondo(TARJETA, BORDE)
                elevation = dp(4).toFloat()
                setPadding(dp(10), dp(10), dp(10), dp(10))
                aplicarEfectoToque(this)
                setOnClickListener { abrir(url) }
            }
            item.addView(logo(url, nombre), LinearLayout.LayoutParams(dp(36), dp(36)))
            val datos = columna().apply { setPadding(dp(10), 0, dp(8), 0) }
            datos.addView(texto(nombre, 13f).apply {
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
            })
            datos.addView(texto(Uri.parse(url).host ?: url, 11f, GRIS))
            item.addView(datos, peso())
            item.addView(texto("▶ Reanudar", 12f).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(AZUL, CIAN)
                ).apply { cornerRadius = dp(Estilos.REDONDEADO).toFloat() }
                setPadding(dp(10), dp(7), dp(10), dp(7))
            })
            historial.addView(item, margen(10))
        }
    }

    // --- Efectos y animaciones ---

    private fun animarPulso(view: View) {
        ObjectAnimator.ofFloat(view, "alpha", 1f, 0.35f).apply {
            duration = 1100
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun aplicarEfectoToque(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
    }

    private fun tarjeta(encabezado: String, iconoRes: Int? = null) = columna().apply {
        background = fondo(TARJETA, BORDE)
        elevation = dp(4).toFloat()
        setPadding(dp(14), dp(12), dp(14), dp(12))

        val cabeceraTarjeta = fila().apply { gravity = Gravity.CENTER_VERTICAL }
        if (iconoRes != null) {
            cabeceraTarjeta.addView(ImageView(this@MainActivity).apply {
                setImageResource(iconoRes)
                setColorFilter(Color.parseColor("#CBD5E1"))
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
        }
        cabeceraTarjeta.addView(texto(encabezado, 15f).apply {
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 0)
        })
        addView(cabeceraTarjeta)
    }
    private fun titulo(valor: String) = texto(valor, 15f).apply {
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    private fun cuadro(letras: String, color: Int, tamano: Float) = texto(letras, tamano).apply {
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, 0)
        background = fondo(color)
    }

    private fun texto(valor: String, tamano: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = valor
        textSize = tamano
        setTextColor(color)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun columna() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fila() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun peso() = LinearLayout.LayoutParams(0, AJUSTE, 1f)
    private fun margen(arriba: Int = 14) = LinearLayout.LayoutParams(ANCHO, AJUSTE).apply { topMargin = dp(arriba) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun fondo(color: Int, borde: Int? = null, punteado: Boolean = false) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(Estilos.REDONDEADO).toFloat()
            if (borde != null) {
                val guion = if (punteado) dp(5).toFloat() else 0f
                setStroke(dp(1), borde, guion, guion)
            }
        }

    private fun avisar(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
}