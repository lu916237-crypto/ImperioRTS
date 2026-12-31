package com.seuapp.imperio

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlin.math.hypot

class MainActivity : Activity() {

    private lateinit var engine: EmpireEngine
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var rootLayout: FrameLayout
    private lateinit var viewCidadeContainer: FrameLayout
    private lateinit var bgImageView: ImageView
    private lateinit var cityLifeOverlay: CityLifeOverlayView
    private lateinit var camadaPrediosClicaveis: FrameLayout

    private lateinit var viewReinoContainer: FrameLayout
    private lateinit var kingdomMapView: KingdomMapView

    private lateinit var txtRecursos: TextView
    private lateinit var txtEraTitulo: TextView
    private lateinit var txtLogVivo: TextView
    private lateinit var btnAlternarMundo: Button
    private lateinit var painelPredioModal: LinearLayout
    private lateinit var containerModal: LinearLayout

    private var modoMapaReino = false
    private var modalAberto = false
    private var contadorTick = 0

    // Controle de câmera livre do Mapa do Reino (4000 x 3000)
    private var escalaReino = 0.85f
    private var posXReino = 0f
    private var posYReino = 0f
    private var inicioToqueX = 0f
    private var inicioToqueY = 0f
    private var ultimoToqueX = 0f
    private var ultimoToqueY = 0f
    private var arrastando = false
    private lateinit var scaleDetector: ScaleGestureDetector

    private val eventosVisuais = listOf(
        "👆 Toque diretamente em qualquer casa ou construção da cidade para evoluir!",
        "🗺️ Toque em 'MAPA DO REINO' no canto direito para explorar o continente!",
        "🌾 Aldeões colhendo trigo nos campos ao redor da Casa Principal...",
        "🛡️ Sentinelas patrulhando as estradas da cidadela..."
    )

    private val loopProducao = object : Runnable {
        override fun run() {
            engine.processarTick(1.0)
            atualizarBarraTopo()

            contadorTick++
            if (contadorTick % 6 == 0) {
                txtLogVivo.text = eventosVisuais[(contadorTick / 6) % eventosVisuais.size]
            }

            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )

        engine = EmpireEngine()
        configurarGestosReino()
        construirInterfaceCompleta()
        atualizarFundoEra()
        desenharMarcadoresPredios()
        atualizarBarraTopo()

        handler.post(loopProducao)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(loopProducao)
    }

    private fun configurarGestosReino() {
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (modoMapaReino && !modalAberto) {
                    escalaReino = (escalaReino * detector.scaleFactor).coerceIn(0.45f, 1.6f)
                    aplicarCameraReino()
                }
                return true
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (modoMapaReino && !modalAberto) {
            scaleDetector.onTouchEvent(ev)

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    inicioToqueX = ev.rawX
                    inicioToqueY = ev.rawY
                    ultimoToqueX = ev.rawX
                    ultimoToqueY = ev.rawY
                    arrastando = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (arrastando && !scaleDetector.isInProgress) {
                        val dx = ev.rawX - ultimoToqueX
                        val dy = ev.rawY - ultimoToqueY
                        posXReino += dx
                        posYReino += dy
                        aplicarCameraReino()
                        ultimoToqueX = ev.rawX
                        ultimoToqueY = ev.rawY
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dist = hypot(ev.rawX - inicioToqueX, ev.rawY - inicioToqueY)
                    if (dist < 20f && ev.actionMasked == MotionEvent.ACTION_UP) {
                        val xMundo = (ev.rawX - posXReino) / escalaReino
                        val yMundo = (ev.rawY - posYReino) / escalaReino
                        val entidade = kingdomMapView.tocarNoMapa(xMundo, yMundo)
                        if (entidade != null) {
                            abrirPainelEntidadeReino(entidade)
                        }
                    }
                    arrastando = false
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun aplicarCameraReino() {
        val wTela = rootLayout.width.toFloat()
        val hTela = rootLayout.height.toFloat()
        if (wTela == 0f || hTela == 0f) return

        val largMundo = kingdomMapView.larguraMapa * escalaReino
        val altMundo = kingdomMapView.alturaMapa * escalaReino

        val minX = wTela - largMundo
        val minY = hTela - altMundo

        posXReino = if (minX < 0f) posXReino.coerceIn(minX, 0f) else (wTela - largMundo) / 2f
        posYReino = if (minY < 0f) posYReino.coerceIn(minY, 0f) else (hTela - altMundo) / 2f

        kingdomMapView.pivotX = 0f
        kingdomMapView.pivotY = 0f
        kingdomMapView.scaleX = escalaReino
        kingdomMapView.scaleY = escalaReino
        kingdomMapView.translationX = posXReino
        kingdomMapView.translationY = posYReino
    }

    private fun construirInterfaceCompleta() {
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0D0F12"))
        }

        // =========================================================================
        // 1. VISÃO DA CIDADE (100% TELA CHEIA + PRÉDIOS CLICÁVEIS DIRETO NO CENÁRIO)
        // =========================================================================
        viewCidadeContainer = FrameLayout(this)

        bgImageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        viewCidadeContainer.addView(bgImageView, FrameLayout.LayoutParams(-1, -1))

        cityLifeOverlay = CityLifeOverlayView(this, engine)
        viewCidadeContainer.addView(cityLifeOverlay, FrameLayout.LayoutParams(-1, -1))

        camadaPrediosClicaveis = FrameLayout(this)
        viewCidadeContainer.addView(camadaPrediosClicaveis, FrameLayout.LayoutParams(-1, -1))

        rootLayout.addView(viewCidadeContainer, FrameLayout.LayoutParams(-1, -1))

        // =========================================================================
        // 2. VISÃO DO MAPA DO REINO (4000 x 3000 PX ARRASTÁVEL LIVREMENTE)
        // =========================================================================
        viewReinoContainer = FrameLayout(this).apply {
            visibility = View.GONE
        }
        kingdomMapView = KingdomMapView(this, engine)
        viewReinoContainer.addView(
            kingdomMapView,
            FrameLayout.LayoutParams(kingdomMapView.larguraMapa.toInt(), kingdomMapView.alturaMapa.toInt())
        )
        rootLayout.addView(viewReinoContainer, FrameLayout.LayoutParams(-1, -1))

        // =========================================================================
        // 3. HUD SUPERIOR E INFERIOR FIXOS
        // =========================================================================
        val hudColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 16, 24, 16)
        }

        val barraTopo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(22, 10, 22, 10)
            background = criarCardImperial("#D910141B", "#C5A059")
        }

        txtEraTitulo = TextView(this).apply {
            textSize = 14f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#E5C158"))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }

        txtRecursos = TextView(this).apply {
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.END
        }

        barraTopo.addView(txtEraTitulo)
        barraTopo.addView(txtRecursos)
        hudColumn.addView(barraTopo)

        val espacoCentral = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = 12
                bottomMargin = 12
            }
        }

        // Painel modal que abre ao clicar em uma Casa na Cidade ou Inimigo/Mina no Reino
        painelPredioModal = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 18, 24, 18)
            background = criarCardImperial("#F212161E", "#E5C158")
            visibility = View.GONE
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        val btnFecharModal = Button(this).apply {
            text = "✖ FECHAR JANELA"
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#E5C158"))
                        background = criarCardImperial("#CC1E2530", "#8C6D3F")
            setOnClickListener { fecharModal() }
        }
        painelPredioModal.addView(btnFecharModal)

        val scrollModal = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 12 }
        }
        containerModal = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollModal.addView(containerModal)
        painelPredioModal.addView(scrollModal)

        espacoCentral.addView(painelPredioModal)
        hudColumn.addView(espacoCentral)

        val barraInferior = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        txtLogVivo = TextView(this).apply {
            text = eventosVisuais[0]
            textSize = 12f
            setTextColor(Color.parseColor("#F4E4BC"))
            setPadding(18, 12, 18, 12)
            background = criarCardImperial("#D90D1016", "#6E5630")
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                rightMargin = 12
            }
        }

        btnAlternarMundo = Button(this).apply {
            text = "🗺️ MAPA DO REINO"
            textSize = 13f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#10141B"))
            background = criarCardImperial("#E5C158", "#FFF3B0")
            setPadding(28, 14, 28, 14)
            setOnClickListener { alternarVisaoCidadeReino() }
        }

        barraInferior.addView(txtLogVivo)
        barraInferior.addView(btnAlternarMundo)
        hudColumn.addView(barraInferior)

        rootLayout.addView(hudColumn, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootLayout)
    }

    private fun desenharMarcadoresPredios() {
        camadaPrediosClicaveis.post {
            camadaPrediosClicaveis.removeAllViews()
            val w = camadaPrediosClicaveis.width
            val h = camadaPrediosClicaveis.height
            if (w == 0 || h == 0) return@post

            val predios = listOf(
                Triple("👑 CASA PRINCIPAL (Era ${engine.estado.eraAtual.ordinal + 1})", 0.34f, 0.38f) to "CASTELO",
                Triple("🌾 FAZENDA (Nv.${engine.estado.niveisConstrucoes[TipoConstrucao.FAZENDA] ?: 0})", 0.72f, 0.34f) to "FAZENDA",
                Triple("🪵 SERRARIA (Nv.${engine.estado.niveisConstrucoes[TipoConstrucao.SERRARIA] ?: 0})", 0.58f, 0.66f) to "SERRARIA",
                Triple("⚔️ QUARTEL (${engine.estado.exercito.values.sum()} Tropas)", 0.62f, 0.21f) to "QUARTEL",
                Triple("🛡️ MURALHA E MINAS", 0.24f, 0.62f) to "DEFESA_MINAS"
            )

            for ((info, acao) in predios) {
                val (titulo, xNorm, yNorm) = info
                val placa = TextView(this).apply {
                    text = titulo
                    textSize = 11f
                    setTypeface(Typeface.DEFAULT_BOLD)
                    setTextColor(Color.parseColor("#FFF8DC"))
                    setPadding(16, 8, 16, 8)
                    background = criarCardImperial("#CC12161E", "#E5C158")
                    setOnClickListener { abrirMenuPredio(acao) }
                }
                placa.measure(0, 0)
                val lp = FrameLayout.LayoutParams(-2, -2).apply {
                    leftMargin = ((xNorm * w) - (placa.measuredWidth / 2)).toInt().coerceIn(10, w - placa.measuredWidth - 10)
                    topMargin = ((yNorm * h) - (placa.measuredHeight / 2)).toInt().coerceIn(70, h - placa.measuredHeight - 80)
                }
                camadaPrediosClicaveis.addView(placa, lp)
            }
        }
    }

    private fun alternarVisaoCidadeReino() {
        fecharModal()
        modoMapaReino = !modoMapaReino
        if (modoMapaReino) {
            viewCidadeContainer.visibility = View.GONE
            viewReinoContainer.visibility = View.VISIBLE
            btnAlternarMundo.text = "🏰 MINHA CIDADE"
            txtLogVivo.text = "🗺️ Arraste com o dedo para explorar o Reino e toque nas Minas ou Inimigos!"
            rootLayout.post {
                escalaReino = 0.85f
                posXReino = (rootLayout.width - (kingdomMapView.larguraMapa * escalaReino)) / 2f
                posYReino = (rootLayout.height - (kingdomMapView.alturaMapa * escalaReino)) / 2f
                aplicarCameraReino()
            }
        } else {
            viewReinoContainer.visibility = View.GONE
            viewCidadeContainer.visibility = View.VISIBLE
            btnAlternarMundo.text = "🗺️ MAPA DO REINO"
            txtLogVivo.text = "👆 Toque diretamente em qualquer construção da cidade para evoluir!"
            desenharMarcadoresPredios()
        }
    }

    private fun abrirMenuPredio(acao: String) {
        modalAberto = true
        painelPredioModal.visibility = View.VISIBLE
        containerModal.removeAllViews()

        when (acao) {
            "CASTELO" -> {
                val proximaEra = engine.estado.eraAtual.proximaEra()
                if (proximaEra != null) {
                    containerModal.addView(
                        criarCardAcao(
                            titulo = "👑 EVOLUIR CASA PRINCIPAL PARA: ${proximaEra.titulo.uppercase()}",
                            descricao = "Transforma toda a arquitetura da cidade e multiplica a produção por ${proximaEra.multiplicadorProducao}x!\nCusto: 🌾${proximaEra.custoComida}  🪵${proximaEra.custoMadeira}  🪙${proximaEra.custoOuro}  🪨${proximaEra.custoPedra}",
                            botaoTexto = "EVOLUIR CIDADE AGORA",
                            corBorda = "#E5C158"
                        ) {
                            if (engine.avancarEra()) {
                                atualizarFundoEra()
                                desenharMarcadoresPredios()
                                fecharModal()
                                Toast.makeText(this, "Cidade evoluída para ${proximaEra.titulo}!", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(this, "Recursos insuficientes!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                } else {
                    containerModal.addView(
                        criarCardAcao(
                            titulo = "👑 ERA IMPERIAL MÁXIMA ALCANÇADA",
                            descricao = "Sua Casa Principal atingiu o auge da civilização.",
                            botaoTexto = "CONCLUÍDO",
                            corBorda = "#E5C158"
                        ) { fecharModal() }
                    )
                }
            }

            "FAZENDA" -> adicionarCardConstrucao(TipoConstrucao.FAZENDA)
            "SERRARIA" -> adicionarCardConstrucao(TipoConstrucao.SERRARIA)

            "DEFESA_MINAS" -> {
                adicionarCardConstrucao(TipoConstrucao.MINA_OURO)
                adicionarCardConstrucao(TipoConstrucao.PEDREIRA)
                adicionarCardConstrucao(TipoConstrucao.MURALHA)
                adicionarCardConstrucao(TipoConstrucao.TORRE_VIGIA)
            }

            "QUARTEL" -> {
                TipoTropa.values().forEach { tropa ->
                    val desbloqueado = engine.estado.eraAtual.ordinal >= tropa.eraMinima.ordinal
                    val qtdAtual = engine.estado.exercito[tropa] ?: 0
                    val desc = if (desbloqueado) {
                        "No Quartel: $qtdAtual | Ataque: ${tropa.ataque} | Defesa: ${tropa.defesa}\nCusto: 🌾${tropa.custoComida}  🪵${tropa.custoMadeira}  🪙${tropa.custoOuro}"
                    } else {
                        "🔒 Desbloqueia na ${tropa.eraMinima.titulo}"
                    }
                    containerModal.addView(
                        criarCardAcao(
                            titulo = "⚔️ ${tropa.nome} ($qtdAtual)",
                            descricao = desc,
                            botaoTexto = if (desbloqueado) "TREINAR +1" else "BLOQUEADO",
                            corBorda = if (desbloqueado) "#8C6D3F" else "#3A3F47"
                        ) {
                            if (desbloqueado && engine.recrutarTropa(tropa, 1)) {
                                cityLifeOverlay.sincronizarExercitoVisual()
                                desenharMarcadoresPredios()
                                abrirMenuPredio("QUARTEL")
                            }
                        }
                    )
                }
            }
        }
    }

    private fun adicionarCardConstrucao(construcao: TipoConstrucao) {
        val desbloqueado = engine.estado.eraAtual.ordinal >= construcao.eraMinima.ordinal
        val nivel = engine.estado.niveisConstrucoes[construcao] ?: 0
        val (custoMad, custoPed) = engine.custoConstrucao(construcao)
        val desc = if (desbloqueado) {
            "Nível atual: $nivel | Produção base: +${construcao.producaoPorSegundoBase}/s\nCusto de melhoria: 🪵$custoMad Madeira  🪨$custoPed Pedra"
        } else {
            "🔒 Requer ${construcao.eraMinima.titulo}"
        }

        containerModal.addView(
            criarCardAcao(
                titulo = "${construcao.nome} (Nível $nivel)",
                descricao = desc,
                botaoTexto = if (desbloqueado) "MELHORAR CONSTRUÇÃO" else "BLOQUEADO",
                corBorda = if (desbloqueado) "#5C6B73" else "#3A3F47"
            ) {
                if (desbloqueado && engine.melhorarConstrucao(construcao)) {
                    desenharMarcadoresPredios()
                    abrirMenuPredio(if (construcao == TipoConstrucao.FAZENDA) "FAZENDA" else if (construcao == TipoConstrucao.SERRARIA) "SERRARIA" else "DEFESA_MINAS")
                } else {
                    Toast.makeText(this, "Recursos insuficientes!", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun abrirPainelEntidadeReino(entidade: KingdomMapView.EntidadeMapa) {
        modalAberto = true
        painelPredioModal.visibility = View.VISIBLE
        containerModal.removeAllViews()

        val ehInimigo = entidade.tipo == "BARBARO" || entidade.tipo == "CASTELO_INIMIGO"
        containerModal.addView(
            criarCardAcao(
                titulo = "📍 ${entidade.nome} (Nível ${entidade.nivel})",
                descricao = if (ehInimigo) {
                    "Força hostil no Mapa do Reino! Envie sua cavalaria para atacar e saquear recursos."
                } else {
                    "Depósito natural de recursos (${entidade.recursoRestante} disponíveis). Envie trabalhadores para coletar."
                },
                botaoTexto = if (ehInimigo) "⚔️ MARCHAR E ATACAR" else "📦 ENVIAR COLETA",
                corBorda = if (ehInimigo) "#DC2626" else "#E5C158"
            ) {
                kingdomMapView.iniciarMarcha(entidade)
                fecharModal()
                txtLogVivo.text = "🐎 Tropas marchando em direção a ${entidade.nome}!"
            }
        )
    }

    private fun fecharModal() {
        modalAberto = false
        painelPredioModal.visibility = View.GONE
    }

    private fun atualizarBarraTopo() {
        val e = engine.estado
        val prod = engine.calcularProducaoPorSegundo()
        txtEraTitulo.text = "👑 ${e.eraAtual.titulo.uppercase()}"
        txtRecursos.text = String.format(
            "🌾 %.0f (+%.1f/s)   🪵 %.0f (+%.1f/s)   🪙 %.0f (+%.1f/s)   🪨 %.0f (+%.1f/s)",
            e.comida, prod["COMIDA"],
            e.madeira, prod["MADEIRA"],
            e.ouro, prod["OURO"],
            e.pedra, prod["PEDRA"]
        )
    }

    private fun atualizarFundoEra() {
        val resId = resources.getIdentifier(
            engine.estado.eraAtual.imagemFundoResName,
            "drawable",
            packageName
        )
        if (resId != 0) {
            bgImageView.setImageResource(resId)
        } else {
            bgImageView.setBackgroundColor(Color.parseColor("#1B222C"))
        }
    }

    private fun criarCardAcao(
        titulo: String,
        descricao: String,
        botaoTexto: String,
        corBorda: String,
        onClick: () -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 16, 22, 16)
            background = criarCardImperial("#E6161B24", corBorda)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 14 }
        }
        val tvT = TextView(this).apply {
            text = titulo
            textSize = 15f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
        }
        val tvD = TextView(this).apply {
            text = descricao
            textSize = 12f
            setTextColor(Color.parseColor("#C2C9D6"))
            setPadding(0, 6, 0, 12)
        }
        val btn = Button(this).apply {
            text = botaoTexto
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.WHITE)
            background = criarCardImperial("#CC2A3342", corBorda)
            setOnClickListener { onClick() }
        }
        box.addView(tvT)
        box.addView(tvD)
        box.addView(btn)
        return box
    }

    private fun criarCardImperial(corFundo: String, corBorda: String): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(corFundo))
            setStroke(2, Color.parseColor(corBorda))
            cornerRadius = 12f
        }
    }
}

