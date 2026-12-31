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
import android.view.View
import android.view.WindowManager
import android.widget.*

class MainActivity : Activity() {

    private lateinit var engine: EmpireEngine
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var rootLayout: FrameLayout
    private lateinit var bgImageView: ImageView
    private lateinit var txtRecursos: TextView
    private lateinit var txtEraTitulo: TextView
    private lateinit var txtEraDescricao: TextView
    private lateinit var containerConteudo: LinearLayout

    private var abaAtual = "VILA"

    private val loopProducao = object : Runnable {
        override fun run() {
            engine.processarTick(1.0)
            atualizarBarraTopo()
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
        construirInterfaceRealista()
        atualizarFundoEra()
        renderizarAba()

        handler.post(loopProducao)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(loopProducao)
    }

    private fun construirInterfaceRealista() {
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0D0F12"))
        }

        bgImageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.55f
        }
        rootLayout.addView(bgImageView, FrameLayout.LayoutParams(-1, -1))

        val overlayEscuro = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#D90A0C10"),
                    Color.parseColor("#660A0C10"),
                    Color.parseColor("#E60A0C10")
                )
            )
        }
        rootLayout.addView(overlayEscuro, FrameLayout.LayoutParams(-1, -1))

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 24)
        }

        val painelTopo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 20, 28, 20)
            background = criarCardImperial("#CC14181F", "#C5A059")
        }

        txtEraTitulo = TextView(this).apply {
            textSize = 20f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#E5C158"))
        }

        txtEraDescricao = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#B0B8C4"))
            setPadding(0, 4, 0, 12)
        }

        txtRecursos = TextView(this).apply {
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.WHITE)
        }

        painelTopo.addView(txtEraTitulo)
        painelTopo.addView(txtEraDescricao)
        painelTopo.addView(txtRecursos)
        mainColumn.addView(painelTopo)

        val scrollView = ScrollView(this).apply {
            val params = LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = 24
                bottomMargin = 24
            }
            layoutParams = params
        }

        containerConteudo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(containerConteudo)
        mainColumn.addView(scrollView)

        val barraInferior = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        barraInferior.addView(criarBotaoAba("CIDADELA", "VILA"))
        barraInferior.addView(criarBotaoAba("EXÉRCITO", "QUARTEL"))
        barraInferior.addView(criarBotaoAba("SAQUEAR MAPA", "GUERRA"))

        mainColumn.addView(barraInferior)
        rootLayout.addView(mainColumn, FrameLayout.LayoutParams(-1, -1))
        setContentView(rootLayout)
    }

    private fun criarBotaoAba(texto: String, abaDestino: String): Button {
        return Button(this).apply {
            text = texto
            textSize = 13f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
            background = criarCardImperial("#E61C222D", "#8C6D3F")
            val params = LinearLayout.LayoutParams(0, -2, 1f).apply {
                setMargins(8, 0, 8, 0)
            }
            layoutParams = params
            setOnClickListener {
                abaAtual = abaDestino
                renderizarAba()
            }
        }
    }

    private fun atualizarBarraTopo() {
        val e = engine.estado
        val prod = engine.calcularProducaoPorSegundo()
        txtEraTitulo.text = "⚔️ ${e.eraAtual.titulo.uppercase()}"
        txtEraDescricao.text = e.eraAtual.descricao
        txtRecursos.text = String.format(
            "🌾 %.0f (+%.1f/s)   🪵 %.0f (+%.1f/s)\n🪙 %.0f (+%.1f/s)   🪨 %.0f (+%.1f/s)",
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

        when (abaAtual) {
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
                    renderizarAba()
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
                    renderizarAba()
                } else {
                    Toast.makeText(this, "Não foi possível evoluir esta estrutura.", Toast.LENGTH_SHORT).show()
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
            setPadding(8, 0, 8, 16)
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
                    renderizarAba()
                } else {
                    Toast.makeText(this, "Recursos insuficientes para treinar tropa.", Toast.LENGTH_SHORT).show()
                }
            }
            containerConteudo.addView(card)
        }
    }

    private fun renderizarAbaGuerra() {
        val alvos = engine.gerarAlvosMapa()
        alvos.forEach { alvo ->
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
        val tropasDisponiveis = engine.estado.exercito.filter { it.value > 0 }
        if (tropasDisponiveis.isEmpty()) {
            Toast.makeText(this, "Você não possui tropas no quartel para atacar!", Toast.LENGTH_SHORT).show()
            return
        }

        val relatorio = engine.executarSaque(alvo, tropasDisponiveis)
        renderizarAba()

        val perdasTexto = relatorio.tropasPerdidas.entries.joinToString("\n") {
            "- ${it.key.nome}: ${it.value} baixas"
        }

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
            setPadding(24, 20, 24, 20)
            background = criarCardImperial("#D914181F", corBorda)
            val params = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 18
            }
            layoutParams = params
        }

        val tvTitulo = TextView(this).apply {
            text = titulo
            textSize = 16f
            setTypeface(Typeface.SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F4E4BC"))
        }

        val tvSub = TextView(this).apply {
            text = subtitulo
            textSize = 13f
            setTextColor(Color.parseColor("#C2C9D6"))
            setPadding(0, 8, 0, 14)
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
            setStroke(3, Color.parseColor(corBorda))
            cornerRadius = 14f
        }
    }
}
