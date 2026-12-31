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

class MainActivity : Activity() {

    private lateinit var engine: EmpireEngine
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var rootLayout: FrameLayout
    private lateinit var mundoContainer: FrameLayout
    private lateinit var bgImageView: ImageView
    private lateinit var cityLifeOverlay: CityLifeOverlayView
    private lateinit var txtRecursos: TextView
    private lateinit var txtEraTitulo: TextView
    private lateinit var txtLogVivo: TextView
    private lateinit var painelJanela: LinearLayout
    private lateinit var containerConteudo: LinearLayout

    private var abaAberta: String? = null
    private var contadorTick = 0

    private var escalaCamera = 1.75f
    private var posXCamera = 0f
    private var posYCamera = 0f
    private var ultimoToqueX = 0f
    private var ultimoToqueY = 0f
    private var arrastando = false
    private lateinit var scaleDetector: ScaleGestureDetector

    private val eventosVisuais = listOf(
        "🌾 Aldeões colhendo trigo nos campos ao redor da vila...",
        "🪓 Lenhadores transportando toras pela estrada de terra...",
        "👁️ Arraste o dedo na tela para explorar os arredores e vigiar inimigos!",
        "🛡️ Sentinelas patrulhando a entrada principal...",
        "🐎 Cavalaria rondando as estradas ao redor da cidadela..."
    )

    private val loopProducao = object : Runnable {
        override fun run() {
            engine.processarTick(1.0)
            atualizarBarraTopo()

            contadorTick++
            if (contadorTick % 5 == 0) {
                val frase = eventosVisuais[(contadorTick / 5) % eventosVisuais.size]
                txtLogVivo.text = frase
            }

            if (contadorTick % 35 == 0) {
                cityLifeOverlay.dispararInvasaoVisual()
                txtLogVivo.text = "⚠️ ALERTA: Batedores inimigos avistados avançando pelo leste!"
                txtLogVivo.setTextColor(Color.parseColor("#FF6B6B"))
            } else if (contadorTick % 35 == 8) {
                txtLogVivo.setTextColor(Color.parseColor("#F4E4BC"))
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
        configurarGestosCamera()
        construirInterfaceInterativa()
        atualizarFundoEra()
        atualizarBarraTopo()

        handler.post(loopProducao)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(loopProducao)
    }

    private fun configurarGestosCamera() {
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                escalaCamera = (escalaCamera * detector.scaleFactor).coerceIn(1.0f, 3.0f)
                aplicarTransformacaoCamera()
                return true
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (abaAberta == null) {
            scaleDetector.onTouchEvent(ev)

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    ultimoToqueX = ev.rawX
                    ultimoToqueY = ev.rawY
                    arrastando = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (arrastando && !scaleDetector.isInProgress) {
                        val dx = ev.rawX - ultimoToqueX
                        val dy = ev.rawY - ultimoToqueY
                        posXCamera += dx
                        posYCamera += dy
                        aplicarTransformacaoCamera()
                        ultimoToqueX = ev.rawX
                        ultimoToqueY = ev.rawY
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    arrastando = false
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun aplicarTransformacaoCamera() {
        if (mundoContainer.width == 0 || mundoContainer.height == 0) return
        val maxDeslocX = (mundoContainer.width * (escalaCamera - 1f)) / 2f
        val maxDeslocY = (mundoContainer.height * (escalaCamera - 1f)) / 2f

        posXCamera = posXCamera.coerceIn(-maxDeslocX, maxDeslocX)
        posYCamera = posYCamera.coerceIn(-maxDeslocY, maxDeslocY)

        mundoContainer.scaleX = escalaCamera
        mundoContainer.scaleY = escalaCamera
        mundoContainer.translationX = posXCamera
        mundoContainer.translationY = posYCamera
    }

    private fun construirInterfaceInterativa() {
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0D0F12"))
        }

        mundoContainer = FrameLayout(this).apply {
            scaleX = escalaCamera
            scaleY = escalaCamera
        }

        bgImageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        mundoContainer.addView(bgImageView, FrameLayout.LayoutParams(-1, -1))

        cityLifeOverlay = CityLifeOverlayView(this, engine)
        mundoContainer.addView(cityLifeOverlay, FrameLayout.LayoutParams(-1, -1))

        rootLayout.addView(mundoContainer, FrameLayout.LayoutParams(-1, -1))

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 18, 24, 18)
        }

        val barraTopo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 12, 24, 12)
            background = criarCardImperial("#CC10141B", "#C5A059")
        }

        txtEraTitulo = TextView(this).apply {
            textSize = 15f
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
        mainColumn.addView(barraTopo)

        val areaCentral = FrameLayout(this).apply {
            val params = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = 14
                bottomMargin = 14
            }
            layoutParams = params
        }

        txtLogVivo = TextView(this).apply {
            text = eventosVisuais[0]
            textSize = 12f
            setTextColor(Color.parseColor("#F4E4BC"))
            setPadding(20, 10, 20, 10)
            background = criarCardImperial("#CC0D1016", "#6E5630")
            val lp = FrameLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.BOTTOM or Gravity.START
            }
            layoutParams = lp
        }
        areaCentral.addView(txtLogVivo)

        val btnCentralizar = Button(this).apply {
            text = "🎯 CENTRALIZAR"
            textSize = 11f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
            background = criarCardImperial("#CC161B24", "#8C6D3F")
            val lp = FrameLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.BOTTOM or Gravity.END
            }
            layoutParams = lp
            setOnClickListener {
                escalaCamera = 1.75f
                posXCamera = 0f
                posYCamera = 0f
                aplicarTransformacaoCamera()
            }
        }
        areaCentral.addView(btnCentralizar)

        painelJanela = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 18, 24, 18)
            background = criarCardImperial("#EB12161E", "#C5A059")
            visibility = View.GONE
            isClickable = true
            val lp = FrameLayout.LayoutParams(-1, -1)
            layoutParams = lp
        }

        val btnFechar = Button(this).apply {
            text = "✖ FECHAR E EXPLORAR MAPA"
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#E5C158"))
            background = criarCardImperial("#CC1E2530", "#8C6D3F")
            setOnClickListener { fecharJanela() }
        }
        painelJanela.addView(btnFechar)

        val scrollView = ScrollView(this).apply {
            val params = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = 14
            }
            layoutParams = params
        }

        containerConteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(containerConteudo)
        painelJanela.addView(scrollView)

        areaCentral.addView(painelJanela)
        mainColumn.addView(areaCentral)

        val barraInferior = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        barraInferior.addView(criarBotaoAba("🏛️ CIDADELA", "VILA"))
        barraInferior.addView(criarBotaoAba("⚔️ EXÉRCITO", "QUARTEL"))
        barraInferior.addView(criarBotaoAba("🔥 SAQUEAR MAPA", "GUERRA"))

        mainColumn.addView(barraInferior)
        rootLayout.addView(mainColumn, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootLayout)
    }

    private fun criarBotaoAba(texto: String, abaDestino: String): Button {
        return Button(this).apply {
            text = texto
            textSize = 12f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
            background = criarCardImperial("#E6161B24", "#A68246")
            val params = LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(6, 0, 6, 0)
            }
            layoutParams = params
            setOnClickListener {
                if (abaAberta == abaDestino) {
                    fecharJanela()
                } else {
                    abaAberta = abaDestino
                    painelJanela.visibility = View.VISIBLE
                    txtLogVivo.visibility = View.GONE
                    renderizarAba()
                }
            }
        }
    }

    private fun fecharJanela() {
        abaAberta = null
        painelJanela.visibility = View.GONE
        txtLogVivo.visibility = View.VISIBLE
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

    private fun renderizarAba() {
        atualizarBarraTopo()
        containerConteudo.removeAllViews()

        when (abaAberta) {
            "VILA" -> renderizarAbaVila()
            "QUARTEL" -> renderizarAbaQuartel()
            "GUERRA" -> renderizarAbaGuerra()
        }
    }

    private fun renderizarAbaVila() {
        val proximaEra = engine.estado.eraAtual.proximaEra()
        if (proximaEra != null) {
            val cardEra = criarPainelItem(
                titulo = "🏛️ AVANÇAR PARA: ${proximaEra.titulo.uppercase()}",
                subtitulo = "Multiplica toda a produção por ${proximaEra.multiplicadorProducao}x e transforma sua cidade.\nCusto: ${proximaEra.custoComida} Comida | ${proximaEra.custoMadeira} Madeira | ${proximaEra.custoOuro} Ouro | ${proximaEra.custoPedra} Pedra",
                textoBotao = "EVOLUIR ERA",
                corBorda = "#E5C158"
            ) {
                if (engine.avancarEra()) {
                    atualizarFundoEra()
                    fecharJanela()
                    Toast.makeText(this, "Seu império alcançou a ${proximaEra.titulo}!", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Recursos insuficientes nos armazéns!", Toast.LENGTH_SHORT).show()
                }
            }
            containerConteudo.addView(cardEra)
        }

        TipoConstrucao.values().forEach { construcao ->
            val desbloqueado = engine.estado.eraAtual.ordinal >= construcao.eraMinima.ordinal
            val nivel = engine.estado.niveisConstrucoes[construcao] ?: 0
            val (custoMad, custoPed) = engine.custoConstrucao(construcao)

            val info = if (desbloqueado) {
                "Nível atual: $nivel | Custo: $custoMad Madeira, $custoPed Pedra"
            } else {
                "🔒 Requer ${construcao.eraMinima.titulo}"
            }

            val card = criarPainelItem(
                titulo = "${construcao.nome} (Nv. $nivel)",
                subtitulo = info,
                textoBotao = if (desbloqueado) "CONSTRUIR" else "BLOQUEADO",
                corBorda = if (desbloqueado) "#5C6B73" else "#3A3F47"
            ) {
                if (desbloqueado && engine.melhorarConstrucao(construcao)) {
                    txtLogVivo.text = "🔨 Construção concluída: ${construcao.nome} Nível ${nivel + 1}!"
                    renderizarAba()
                } else {
                    Toast.makeText(this, "Recursos insuficientes.", Toast.LENGTH_SHORT).show()
                }
            }
            containerConteudo.addView(card)
        }
    }

    private fun renderizarAbaQuartel() {
        val bonusDef = engine.calcularBonusDefesaVila()
        val header = TextView(this).apply {
            text = "🛡️ Defesa da Muralha da Cidade: +$bonusDef%"
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(8, 0, 8, 12)
        }
        containerConteudo.addView(header)

        TipoTropa.values().forEach { tropa ->
            val desbloqueado = engine.estado.eraAtual.ordinal >= tropa.eraMinima.ordinal
            val qtdAtual = engine.estado.exercito[tropa] ?: 0

            val desc = if (desbloqueado) {
                "No Quartel: $qtdAtual | Ataque: ${tropa.ataque} | Defesa: ${tropa.defesa} | Saque: ${tropa.capacidadeSaque}\nCusto: ${tropa.custoComida} Comida, ${tropa.custoMadeira} Madeira, ${tropa.custoOuro} Ouro"
            } else {
                "🔒 Desbloqueia na ${tropa.eraMinima.titulo}"
            }

            val card = criarPainelItem(
                titulo = "⚔️ ${tropa.nome} ($qtdAtual)",
                subtitulo = desc,
                textoBotao = if (desbloqueado) "RECRUTAR +1" else "BLOQUEADO",
                corBorda = if (desbloqueado) "#8C6D3F" else "#3A3F47"
            ) {
                if (desbloqueado && engine.recrutarTropa(tropa, 1)) {
                    cityLifeOverlay.sincronizarExercitoVisual()
                    txtLogVivo.text = "⚔️ Novo ${tropa.nome} recrutado para a guarnição!"
                    renderizarAba()
                } else {
                    Toast.makeText(this, "Recursos insuficientes para treinar tropa.", Toast.LENGTH_SHORT).show()
                }
            }
            containerConteudo.addView(card)
        }
    }

    private fun renderizarAbaGuerra() {
        val alvos: List<AlvoSaque> = engine.gerarAlvosMapa()
        for (alvo in alvos) {
            val desc = "Comandante: ${alvo.comandante} (${alvo.era.titulo})\n" +
                    "Cofres estimados: 🌾${alvo.comidaDisponivel}  🪵${alvo.madeiraDisponivel}  🪙${alvo.ouroDisponivel}  🪨${alvo.pedraDisponivel}\n" +
                    "Muralha inimiga: +${alvo.bonusMuralhaPercentual}% Defesa"

            val card = criarPainelItem(
                titulo = "🔥 ${alvo.nomeVila}",
                subtitulo = desc,
                textoBotao = "ATACAR E SAQUEAR",
                corBorda = "#A63A3A"
            ) {
                iniciarAtaqueTotal(alvo)
            }
            containerConteudo.addView(card)
        }
    }

    private fun iniciarAtaqueTotal(alvo: AlvoSaque) {
        val tropasDisponiveis = mutableMapOf<TipoTropa, Int>()
        for ((tropa, qtd) in engine.estado.exercito) {
            if (qtd > 0) tropasDisponiveis[tropa] = qtd
        }

        if (tropasDisponiveis.isEmpty()) {
            Toast.makeText(this, "Você não possui tropas no quartel para atacar!", Toast.LENGTH_SHORT).show()
            return
        }

        val relatorio = engine.executarSaque(alvo, tropasDisponiveis)
        cityLifeOverlay.sincronizarExercitoVisual()
        fecharJanela()
        txtLogVivo.text = if (relatorio.vitoria) {
            "🏆 Exército retornou vitorioso de ${alvo.nomeVila} carregado de recursos!"
        } else {
            "🩸 Sobreviventes retornaram após ataque frustrado a ${alvo.nomeVila}."
        }

        val sbPerdas = StringBuilder()
        for ((tropa, baixas) in relatorio.tropasPerdidas) {
            sbPerdas.append("- ${tropa.nome}: $baixas baixas\n")
        }
        val perdasTexto = sbPerdas.toString()

        val mensagem = "${relatorio.resumoTexto}\n\n" +
                "📦 RECURSOS SAQUEADOS:\n" +
                "🌾 Comida: +${relatorio.comidaSaqueada}\n" +
                "🪵 Madeira: +${relatorio.madeiraSaqueada}\n" +
                "🪙 Ouro: +${relatorio.ouroSaqueado}\n" +
                "🪨 Pedra: +${relatorio.pedraSaqueada}\n\n" +
                "💀 RELATÓRIO DE BAIXAS:\n$perdasTexto"

        AlertDialog.Builder(this)
            .setTitle(if (relatorio.vitoria) "🏆 RELATÓRIO DE VITÓRIA" else "🩸 RELATÓRIO DE DERROTA")
            .setMessage(mensagem)
            .setPositiveButton("VOLTAR AO COMANDO", null)
            .show()
    }

    private fun criarPainelItem(
        titulo: String,
        subtitulo: String,
        textoBotao: String,
        corBorda: String,
        onClick: () -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 16, 20, 16)
            background = criarCardImperial("#E6161B24", corBorda)
            val params = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 14
            }
            layoutParams = params
        }

        val tvTitulo = TextView(this).apply {
            text = titulo
            textSize = 15f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
        }

        val tvSub = TextView(this).apply {
            text = subtitulo
            textSize = 12f
            setTextColor(Color.parseColor("#C2C9D6"))
            setPadding(0, 6, 0, 10)
        }

        val btn = Button(this).apply {
            text = textoBotao
            textSize = 12f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.WHITE)
            background = criarCardImperial("#CC2A3342", corBorda)
            setOnClickListener { onClick() }
        }

        box.addView(tvTitulo)
        box.addView(tvSub)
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
