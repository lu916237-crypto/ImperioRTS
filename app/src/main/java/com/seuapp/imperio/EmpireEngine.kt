package com.seuapp.imperio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

class EmpireEngine(val estado: EstadoImperio = EstadoImperio()) {

    fun calcularProducaoPorSegundo(): Map<String, Double> {
        val multEra = estado.eraAtual.multiplicadorProducao
        val nivelFazenda = estado.niveisConstrucoes[TipoConstrucao.FAZENDA] ?: 0
        val nivelSerraria = estado.niveisConstrucoes[TipoConstrucao.SERRARIA] ?: 0
        val nivelOuro = estado.niveisConstrucoes[TipoConstrucao.MINA_OURO] ?: 0
        val nivelPedra = estado.niveisConstrucoes[TipoConstrucao.PEDREIRA] ?: 0

        return mapOf(
            "COMIDA" to (nivelFazenda * TipoConstrucao.FAZENDA.producaoPorSegundoBase * multEra),
            "MADEIRA" to (nivelSerraria * TipoConstrucao.SERRARIA.producaoPorSegundoBase * multEra),
            "OURO" to (nivelOuro * TipoConstrucao.MINA_OURO.producaoPorSegundoBase * multEra),
            "PEDRA" to (nivelPedra * TipoConstrucao.PEDREIRA.producaoPorSegundoBase * multEra)
        )
    }

    fun processarTick(segundosPassados: Double = 1.0) {
        val prod = calcularProducaoPorSegundo()
        estado.comida += (prod["COMIDA"] ?: 0.0) * segundosPassados
        estado.madeira += (prod["MADEIRA"] ?: 0.0) * segundosPassados
        estado.ouro += (prod["OURO"] ?: 0.0) * segundosPassados
        estado.pedra += (prod["PEDRA"] ?: 0.0) * segundosPassados
    }

    fun custoConstrucao(tipo: TipoConstrucao): Pair<Int, Int> {
        val nivelAtual = estado.niveisConstrucoes[tipo] ?: 0
        val fator = 1.45.pow(nivelAtual.toDouble())
        val madeiraNecessaria = (tipo.custoBaseMadeira * fator).roundToInt()
        val pedraNecessaria = (tipo.custoBasePedra * fator).roundToInt()
        return Pair(madeiraNecessaria, pedraNecessaria)
    }

    fun melhorarConstrucao(tipo: TipoConstrucao): Boolean {
        if (estado.eraAtual.ordinal < tipo.eraMinima.ordinal) return false
        val (custoMadeira, custoPedra) = custoConstrucao(tipo)

        if (estado.madeira >= custoMadeira && estado.pedra >= custoPedra) {
            estado.madeira -= custoMadeira
            estado.pedra -= custoPedra
            val nivelAtual = estado.niveisConstrucoes[tipo] ?: 0
            estado.niveisConstrucoes[tipo] = nivelAtual + 1
            return true
        }
        return false
    }

    fun avancarEra(): Boolean {
        val proxima = estado.eraAtual.proximaEra() ?: return false
        if (estado.comida >= proxima.custoComida &&
            estado.madeira >= proxima.custoMadeira &&
            estado.ouro >= proxima.custoOuro &&
            estado.pedra >= proxima.custoPedra
        ) {
            estado.comida -= proxima.custoComida
            estado.madeira -= proxima.custoMadeira
            estado.ouro -= proxima.custoOuro
            estado.pedra -= proxima.custoPedra
            estado.eraAtual = proxima
            return true
        }
        return false
    }

    fun recrutarTropa(tipo: TipoTropa, quantidade: Int = 1): Boolean {
        if (estado.eraAtual.ordinal < tipo.eraMinima.ordinal) return false
        val totalComida = tipo.custoComida * quantidade
        val totalMadeira = tipo.custoMadeira * quantidade
        val totalOuro = tipo.custoOuro * quantidade

        if (estado.comida >= totalComida && estado.madeira >= totalMadeira && estado.ouro >= totalOuro) {
            estado.comida -= totalComida
            estado.madeira -= totalMadeira
            estado.ouro -= totalOuro
            estado.exercito[tipo] = (estado.exercito[tipo] ?: 0) + quantidade
            return true
        }
        return false
    }

    fun calcularBonusDefesaVila(): Int {
        val nivelMuralha = estado.niveisConstrucoes[TipoConstrucao.MURALHA] ?: 0
        val nivelTorre = estado.niveisConstrucoes[TipoConstrucao.TORRE_VIGIA] ?: 0
        return (nivelMuralha * TipoConstrucao.MURALHA.bonusDefesaBase) +
               (nivelTorre * TipoConstrucao.TORRE_VIGIA.bonusDefesaBase)
    }

    fun executarSaque(alvo: AlvoSaque, tropasEnviadas: Map<TipoTropa, Int>): RelatorioBatalha {
        tropasEnviadas.forEach { (tipo, qtd) ->
            val atual = estado.exercito[tipo] ?: 0
            estado.exercito[tipo] = max(0, atual - qtd)
        }

        var poderAtaqueTotal = 0.0
        val defLanceiros = alvo.guarnicaoDefesa[TipoTropa.LANCEIRO] ?: 0
        val defArqueiros = alvo.guarnicaoDefesa[TipoTropa.ARQUEIRO] ?: 0
        val defCavaleiros = alvo.guarnicaoDefesa[TipoTropa.CAVALEIRO] ?: 0

        tropasEnviadas.forEach { (tipo, qtd) ->
            var bonusTatico = 1.0
            if (tipo == TipoTropa.CAVALEIRO && defArqueiros > 0) bonusTatico = 1.35
            if (tipo == TipoTropa.ARQUEIRO && defLanceiros > 0) bonusTatico = 1.35
            if (tipo == TipoTropa.LANCEIRO && defCavaleiros > 0) bonusTatico = 1.35
            poderAtaqueTotal += qtd * tipo.ataque * bonusTatico
        }

        var poderDefesaBase = 0.0
        alvo.guarnicaoDefesa.forEach { (tipo, qtd) ->
            poderDefesaBase += qtd * tipo.defesa
        }
        val multiplicadorMuralha = 1.0 + (alvo.bonusMuralhaPercentual / 100.0)
        val poderDefesaTotal = max(10.0, poderDefesaBase * multiplicadorMuralha)

        val vitoria = poderAtaqueTotal > poderDefesaTotal
        val proporcaoPerdasAtacante = if (vitoria) {
            min(0.65, (poderDefesaTotal / max(1.0, poderAtaqueTotal)) * 0.6)
        } else {
            Random.nextDouble(0.75, 0.95)
        }

        val tropasPerdidas = mutableMapOf<TipoTropa, Int>()
        var capacidadeCargaTotal = 0

        tropasEnviadas.forEach { (tipo, qtd) ->
            val perdidos = (qtd * proporcaoPerdasAtacante).roundToInt()
            val sobreviventes = max(0, qtd - perdidos)
            tropasPerdidas[tipo] = perdidos

            estado.exercito[tipo] = (estado.exercito[tipo] ?: 0) + sobreviventes
            capacidadeCargaTotal += sobreviventes * tipo.capacidadeSaque
        }

        var comidaRoubada = 0
        var madeiraRoubada = 0
        var ouroRoubado = 0
        var pedraRoubada = 0

        if (vitoria && capacidadeCargaTotal > 0) {
            val cotaPorRecurso = capacidadeCargaTotal / 4

            comidaRoubada = min(alvo.comidaDisponivel, cotaPorRecurso)
            madeiraRoubada = min(alvo.madeiraDisponivel, cotaPorRecurso)
            ouroRoubado = min(alvo.ouroDisponivel, cotaPorRecurso)
            pedraRoubada = min(alvo.pedraDisponivel, cotaPorRecurso)

            alvo.comidaDisponivel -= comidaRoubada
            alvo.madeiraDisponivel -= madeiraRoubada
            alvo.ouroDisponivel -= ouroRoubado
            alvo.pedraDisponivel -= pedraRoubada

            estado.comida += comidaRoubada
            estado.madeira += madeiraRoubada
            estado.ouro += ouroRoubado
            estado.pedra += pedraRoubada
        }

        val textoResumo = if (vitoria) {
            "VITÓRIA! Suas forças romperam as defesas de ${alvo.nomeVila} e saquearam os armazéns."
        } else {
            "DERROTA! As muralhas de ${alvo.nomeVila} resistiram e seu exército recuou com pesadas baixas."
        }

        return RelatorioBatalha(
            vitoria = vitoria,
            alvoNome = alvo.nomeVila,
            tropasEnviadas = tropasEnviadas,
            tropasPerdidas = tropasPerdidas,
            comidaSaqueada = comidaRoubada,
            madeiraSaqueada = madeiraRoubada,
            ouroSaqueado = ouroRoubado,
            pedraSaqueada = pedraRoubada,
            resumoTexto = textoResumo
        )
    }

    fun gerarAlvosMapa(): List<AlvoSaque> {
        return listOf(
            AlvoSaque(
                id = "vila_1",
                nomeVila = "Aldeia de Vale Verde",
                comandante = "Barão Aldric",
                era = Era.IDADE_DAS_TREVAS,
                distanciaMultiplicador = 1.0,
                comidaDisponivel = 350, madeiraDisponivel = 300, ouroDisponivel = 80, pedraDisponivel = 40,
                guarnicaoDefesa = mapOf(TipoTropa.LANCEIRO to 4),
                bonusMuralhaPercentual = 0
            ),
            AlvoSaque(
                id = "vila_2",
                nomeVila = "Forte da Encosta",
                comandante = "Lorde Vane",
                era = Era.ERA_FEUDAL,
                distanciaMultiplicador = 1.5,
                comidaDisponivel = 800, madeiraDisponivel = 700, ouroDisponivel = 350, pedraDisponivel = 250,
                guarnicaoDefesa = mapOf(TipoTropa.LANCEIRO to 10, TipoTropa.ARQUEIRO to 6),
                bonusMuralhaPercentual = 15
            ),
            AlvoSaque(
                id = "vila_3",
                nomeVila = "Cidadela de Pedra Negra",
                comandante = "Duque Kaelen",
                era = Era.ERA_DOS_CASTELOS,
                distanciaMultiplicador = 2.2,
                comidaDisponivel = 2200, madeiraDisponivel = 1800, ouroDisponivel = 1400, pedraDisponivel = 1100,
                guarnicaoDefesa = mapOf(TipoTropa.LANCEIRO to 15, TipoTropa.ARQUEIRO to 15, TipoTropa.CAVALEIRO to 8),
                bonusMuralhaPercentual = 40
            )
        )
    }
}
