package com.seuapp.imperio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 1. AS 4 ERAS DO IMPÉRIO (Define o visual de fundo e desbloqueios)
enum class Era(
    val titulo: String,
    val descricao: String,
    val custoComida: Int,
    val custoMadeira: Int,
    val custoOuro: Int,
    val custoPedra: Int,
    val multiplicadorProducao: Double,
    val imagemFundoResName: String // Nome da arte realista na pasta res/drawable
) {
    IDADE_DAS_TREVAS(
        titulo = "Idade das Trevas",
        descricao = "Acampamento rústico de madeira e barro. Foco em sobrevivência e coleta.",
        custoComida = 0, custoMadeira = 0, custoOuro = 0, custoPedra = 0,
        multiplicadorProducao = 1.0,
        imagemFundoResName = "era_1_trevas"
    ),
    ERA_FEUDAL(
        titulo = "Era Feudal",
        descricao = "Paliçadas reforçadas, ferrarias e primeiros regimentos organizados.",
        custoComida = 500, custoMadeira = 300, custoOuro = 100, custoPedra = 50,
        multiplicadorProducao = 1.6,
        imagemFundoResName = "era_2_feudal"
    ),
    ERA_DOS_CASTELOS(
        titulo = "Era dos Castelos",
        descricao = "Muralhas de pedra maciça, cavalaria pesada e domínio territorial.",
        custoComida = 1200, custoMadeira = 800, custoOuro = 600, custoPedra = 400,
        multiplicadorProducao = 2.5,
        imagemFundoResName = "era_3_castelos"
    ),
    ERA_IMPERIAL(
        titulo = "Era Imperial",
        descricao = "Fortaleza inexpugnável, armas de cerco com pólvora e comércio global.",
        custoComida = 3000, custoMadeira = 2000, custoOuro = 2000, custoPedra = 1500,
        multiplicadorProducao = 4.0,
        imagemFundoResName = "era_4_imperial"
    );

    fun proximaEra(): Era? {
        val valores = values()
        val proximoIndice = this.ordinal + 1
        return if (proximoIndice < valores.size) valores[proximoIndice] else null
    }
}

// 2. CONSTRUÇÕES DA VILA (Geram recursos por segundo ou dão defesa)
enum class TipoConstrucao(
    val nome: String,
    val eraMinima: Era,
    val custoBaseMadeira: Int,
    val custoBasePedra: Int,
    val producaoPorSegundoBase: Double,
    val bonusDefesaBase: Int
) {
    FAZENDA("Fazenda de Trigo", Era.IDADE_DAS_TREVAS, custoBaseMadeira = 60, custoBasePedra = 0, producaoPorSegundoBase = 2.5, bonusDefesaBase = 0),
    SERRARIA("Acampamento Madeireiro", Era.IDADE_DAS_TREVAS, custoBaseMadeira = 50, custoBasePedra = 0, producaoPorSegundoBase = 2.2, bonusDefesaBase = 0),
    MINA_OURO("Mina de Ouro", Era.ERA_FEUDAL, custoBaseMadeira = 120, custoBasePedra = 40, producaoPorSegundoBase = 1.4, bonusDefesaBase = 0),
    PEDREIRA("Pedreira", Era.ERA_FEUDAL, custoBaseMadeira = 100, custoBasePedra = 20, producaoPorSegundoBase = 1.5, bonusDefesaBase = 0),
    MURALHA("Muralha Defensiva", Era.ERA_FEUDAL, custoBaseMadeira = 80, custoBasePedra = 150, producaoPorSegundoBase = 0.0, bonusDefesaBase = 15),
    TORRE_VIGIA("Torre de Vigia", Era.ERA_DOS_CASTELOS, custoBaseMadeira = 100, custoBasePedra = 200, producaoPorSegundoBase = 0.0, bonusDefesaBase = 25)
}

// 3. TROPAS REALISTAS (Pedra-Papel-Tesoura Tático + Capacidade de Saque)
enum class TipoTropa(
    val nome: String,
    val eraMinima: Era,
    val custoComida: Int,
    val custoMadeira: Int,
    val custoOuro: Int,
    val ataque: Int,
    val defesa: Int,
    val capacidadeSaque: Int, // Quanto recurso cada soldado vivo traz de volta
    val velocidadeMarchaSegundos: Int // Tempo base para atacar um alvo próximo
) {
    LANCEIRO(
        nome = "Lanceiro de Milícia",
        eraMinima = Era.IDADE_DAS_TREVAS,
        custoComida = 50, custoMadeira = 25, custoOuro = 0,
        ataque = 12, defesa = 15, capacidadeSaque = 35, velocidadeMarchaSegundos = 20
    ),
    ARQUEIRO(
        nome = "Arqueiro Longo",
        eraMinima = Era.ERA_FEUDAL,
        custoComida = 40, custoMadeira = 60, custoOuro = 20,
        ataque = 22, defesa = 10, capacidadeSaque = 25, velocidadeMarchaSegundos = 18
    ),
    CAVALEIRO(
        nome = "Cavaleiro Pesado",
        eraMinima = Era.ERA_DOS_CASTELOS,
        custoComida = 100, custoMadeira = 0, custoOuro = 80,
        ataque = 45, defesa = 40, capacidadeSaque = 80, velocidadeMarchaSegundos = 10
    ),
    CANHAO_CERCO(
        nome = "Canhão Bombarda",
        eraMinima = Era.ERA_IMPERIAL,
        custoComida = 0, custoMadeira = 200, custoOuro = 200,
        ataque = 110, defesa = 20, capacidadeSaque = 15, velocidadeMarchaSegundos = 35
    )
}

// 4. ESTADO DO JOGADOR (Salvo no celular e pronto para sincronizar online)
data class EstadoImperio(
    var eraAtual: Era = Era.IDADE_DAS_TREVAS,
    var comida: Double = 999999.0,
    var madeira: Double = 999999.0,
    var ouro: Double = 999999.0,
    var pedra: Double = 999999.0,
    val niveisConstrucoes: MutableMap<TipoConstrucao, Int> = mutableMapOf(
        TipoConstrucao.FAZENDA to 1,
        TipoConstrucao.SERRARIA to 1,
        TipoConstrucao.MINA_OURO to 0,
        TipoConstrucao.PEDREIRA to 0,
        TipoConstrucao.MURALHA to 0,
        TipoConstrucao.TORRE_VIGIA to 0
    ),
    val exercito: MutableMap<TipoTropa, Int> = mutableMapOf(
        TipoTropa.LANCEIRO to 5,
        TipoTropa.ARQUEIRO to 0,
        TipoTropa.CAVALEIRO to 0,
        TipoTropa.CANHAO_CERCO to 0
    )
)

// 5. VILA INIMIGA PARA SAQUE (Offline IA ou Jogador Online)
data class AlvoSaque(
    val id: String,
    val nomeVila: String,
    val comandante: String,
    val era: Era,
    val distanciaMultiplicador: Double, // 1.0 = perto, 2.0 = longe
    var comidaDisponivel: Int,
    var madeiraDisponivel: Int,
    var ouroDisponivel: Int,
    var pedraDisponivel: Int,
    val guarnicaoDefesa: Map<TipoTropa, Int>,
    val bonusMuralhaPercentual: Int
)

// 6. RESULTADO DETALHADO DA BATALHA (Para exibir no Pergaminho de Guerra)
data class RelatorioBatalha(
    val vitoria: Boolean,
    val alvoNome: String,
    val tropasEnviadas: Map<TipoTropa, Int>,
    val tropasPerdidas: Map<TipoTropa, Int>,
    val comidaSaqueada: Int,
    val madeiraSaqueada: Int,
    val ouroSaqueado: Int,
    val pedraSaqueada: Int,
    val resumoTexto: String
)
