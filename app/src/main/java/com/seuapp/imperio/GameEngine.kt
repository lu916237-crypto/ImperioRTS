package com.seuapp.imperio

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.PriorityQueue
import kotlin.math.*

class GameEngine(context: Context) : SurfaceView(context), Runnable {

    private var thread: Thread? = null
    @Volatile private var isPlaying = false
    private val holder: SurfaceHolder = getHolder()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Dimensões do Mundo e Projeção Isométrica 2.5D
    private val mapCols = 40
    private val mapRows = 40
    private val baseTileW = 128f
    private val baseTileH = 64f
    private var zoom = 1.0f
    private var camX = 0f
    private var camY = 0f

    // Gestos e Toque
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var downX = 0f
    private var downY = 0f
    private var isDragging = false
    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())

    // Recursos do Jogador e da IA
    private var comida = 200
    private var madeira = 200
    private var ouro = 100
    private var popAtual = 3
    private var popMax = 5

    private var iaComida = 200
    private var iaMadeira = 200
    private var iaOuro = 100
    private var iaTimer = 0f

    // Entidades e Mapa
    private val grid = Array(mapCols) { IntArray(mapRows) } // 0=Grama, 1=Bloqueado
    private val recursos = mutableListOf<Recurso>()
    private val predios = mutableListOf<Predio>()
    private val unidades = mutableListOf<Unidade>()
    private val projeteis = mutableListOf<Projetil>()

    // Estado de Seleção e Construção
    private var unidadeSelecionada: Unidade? = null
    private var predioSelecionado: Predio? = null
    private var modoConstrucao: TipoPredio? = null
    private var mensagemAviso = ""
    private var avisoTimer = 0f

    // Botões de Interface (HUD)
    private val botoesHud = mutableListOf<BotaoHud>()
    private var minimapaRect = RectF()

    // Gerenciador de Sprites PNG com remoção de fundo branco
    private val spriteManager = SpriteManager(context)

    init {
        iniciarMapa()
    }

    private fun iniciarMapa() {
        recursos.clear()
        predios.clear()
        unidades.clear()
        projeteis.clear()

        for (x in 0 until mapCols) {
            for (y in 0 until mapRows) {
                grid[x][y] = 0
            }
        }

        // Base do Jogador (Canto Superior Esquerdo)
        adicionarPredio(Predio(TipoPredio.CENTRO_VILA, 5, 5, true, 1000, 1000))
        adicionarUnidade(Unidade(TipoUnidade.ALDEAO, 7.5f, 6.5f, true, 40, 40))
        adicionarUnidade(Unidade(TipoUnidade.ALDEAO, 6.5f, 7.5f, true, 40, 40))
        adicionarUnidade(Unidade(TipoUnidade.ALDEAO, 8.0f, 7.5f, true, 40, 40))

        // Recursos iniciais do Jogador
        for (i in 0..5) {
            recursos.add(Recurso(TipoRecurso.ARVORE, 2 + (i % 3), 9 + (i / 3), 150))
            recursos.add(Recurso(TipoRecurso.ARBUSTO, 9 + (i % 3), 3 + (i / 3), 125))
        }
        recursos.add(Recurso(TipoRecurso.MINA_OURO, 3, 12, 500))
        recursos.add(Recurso(TipoRecurso.MINA_OURO, 12, 3, 500))

        // Base da IA Inimiga (Canto Inferior Direito)
        adicionarPredio(Predio(TipoPredio.CENTRO_VILA, 32, 32, false, 1000, 1000))
        adicionarUnidade(Unidade(TipoUnidade.ALDEAO, 30.5f, 31.5f, false, 40, 40))
        adicionarUnidade(Unidade(TipoUnidade.ALDEAO, 31.5f, 30.5f, false, 40, 40))
        adicionarUnidade(Unidade(TipoUnidade.SOLDADO, 29.5f, 29.5f, false, 60, 60))

        // Recursos da IA
        for (i in 0..5) {
            recursos.add(Recurso(TipoRecurso.ARVORE, 35 + (i % 3), 28 + (i / 3), 150))
            recursos.add(Recurso(TipoRecurso.ARBUSTO, 28 + (i % 3), 35 + (i / 3), 125))
        }
        recursos.add(Recurso(TipoRecurso.MINA_OURO, 36, 25, 500))

        // Florestas e Ouro no Centro do Mapa
        for (i in 0..8) {
            recursos.add(Recurso(TipoRecurso.ARVORE, 18 + (i % 3), 18 + (i / 3), 150))
        }
        recursos.add(Recurso(TipoRecurso.MINA_OURO, 16, 22, 600))
        recursos.add(Recurso(TipoRecurso.MINA_OURO, 22, 16, 600))

        atualizarPopulacao()
    }

    override fun run() {
        var lastTime = System.nanoTime()
        while (isPlaying) {
            val now = System.nanoTime()
            val dt = ((now - lastTime) / 1_000_000_000.0f).coerceAtMost(0.05f)
            lastTime = now

            update(dt)
            draw()
        }
    }

    private fun update(dt: Float) {
        if (avisoTimer > 0f) avisoTimer -= dt

        // Atualizar Unidades
        val unidadesMortas = mutableListOf<Unidade>()
        for (u in unidades) {
            if (u.hp <= 0) {
                unidadesMortas.add(u)
                continue
            }
            if (u.cooldownAtaque > 0f) u.cooldownAtaque -= dt

            // Combate Automático de Unidades Militares
            if (u.tipo != TipoUnidade.ALDEAO && u.alvoUnidade == null && u.alvoPredio == null) {
                val inimigo = unidades.firstOrNull { it.isJogador != u.isJogador && dist(u.x, u.y, it.x, it.y) <= u.alcance + 3f }
                if (inimigo != null) {
                    u.alvoUnidade = inimigo
                } else {
                    val predioInimigo = predios.firstOrNull { it.isJogador != u.isJogador && dist(u.x, u.y, it.gx + 1f, it.gy + 1f) <= u.alcance + 4f }
                    if (predioInimigo != null) u.alvoPredio = predioInimigo
                }
            }

            // Executar Ação da Unidade
            when {
                u.alvoUnidade != null -> {
                    val alvo = u.alvoUnidade!!
                    if (alvo.hp <= 0) {
                        u.alvoUnidade = null
                    } else {
                        val d = dist(u.x, u.y, alvo.x, alvo.y)
                        if (d <= u.alcance) {
                            u.caminho.clear()
                            if (u.cooldownAtaque <= 0f) {
                                u.cooldownAtaque = 1.2f
                                if (u.tipo == TipoUnidade.ARQUEIRO) {
                                    projeteis.add(Projetil(u.x, u.y, alvo.x, alvo.y, u.dano, u.isJogador))
                                } else {
                                    alvo.hp -= u.dano
                                }
                            }
                        } else if (u.caminho.isEmpty()) {
                            moverUnidadePara(u, alvo.x, alvo.y)
                        }
                    }
                }
                u.alvoPredio != null -> {
                    val alvo = u.alvoPredio!!
                    if (alvo.hp <= 0) {
                        u.alvoPredio = null
                    } else {
                        val cx = alvo.gx + alvo.tamanho / 2f
                        val cy = alvo.gy + alvo.tamanho / 2f
                        val d = dist(u.x, u.y, cx, cy)
                        if (d <= u.alcance + 1.2f) {
                            u.caminho.clear()
                            if (u.cooldownAtaque <= 0f) {
                                u.cooldownAtaque = 1.3f
                                if (u.tipo == TipoUnidade.ARQUEIRO) {
                                    projeteis.add(Projetil(u.x, u.y, cx, cy, u.dano, u.isJogador))
                                } else {
                                    alvo.hp -= u.dano
                                }
                            }
                        } else if (u.caminho.isEmpty()) {
                            moverUnidadePara(u, cx, cy)
                        }
                    }
                }
                u.tipo == TipoUnidade.ALDEAO && u.alvoRecurso != null -> {
                    processarColetaAldeao(u, dt)
                }
            }

            // Seguir Caminho A*
            if (u.caminho.isNotEmpty()) {
                val proximo = u.caminho.first()
                val dx = proximo.first - u.x
                val dy = proximo.second - u.y
                val d = hypot(dx, dy)
                if (d < 0.1f) {
                    u.x = proximo.first
                    u.y = proximo.second
                    u.caminho.removeAt(0)
                } else {
                    val vel = u.velocidade * dt
                    u.x += (dx / d) * vel
                    u.y += (dy / d) * vel
                }
            }
        }
        if (unidadesMortas.isNotEmpty()) {
            unidades.removeAll(unidadesMortas)
            if (unidadeSelecionada in unidadesMortas) unidadeSelecionada = null
            atualizarPopulacao()
        }

        // Atualizar Prédios e Torres Defensivas
        val prediosDestruidos = mutableListOf<Predio>()
        for (p in predios) {
            if (p.hp <= 0) {
                prediosDestruidos.add(p)
                liberarGridPredio(p)
                continue
            }
            if (p.tipo == TipoPredio.TORRE) {
                if (p.cooldownAtaque > 0f) p.cooldownAtaque -= dt
                if (p.cooldownAtaque <= 0f) {
                    val cx = p.gx + 0.5f
                    val cy = p.gy + 0.5f
                    val alvo = unidades.firstOrNull { it.isJogador != p.isJogador && dist(cx, cy, it.x, it.y) <= 6.5f }
                    if (alvo != null) {
                        p.cooldownAtaque = 1.4f
                        projeteis.add(Projetil(cx, cy, alvo.x, alvo.y, 14, p.isJogador))
                    }
                }
            }
        }
        if (prediosDestruidos.isNotEmpty()) {
            predios.removeAll(prediosDestruidos)
            if (predioSelecionado in prediosDestruidos) predioSelecionado = null
            atualizarPopulacao()
        }

        // Atualizar Projéteis (Flechas)
        val projeteisRemover = mutableListOf<Projetil>()
        for (proj in projeteis) {
            val dx = proj.tx - proj.x
            val dy = proj.ty - proj.y
            val d = hypot(dx, dy)
            if (d < 0.25f) {
                val alvoU = unidades.firstOrNull { it.isJogador != proj.isJogador && dist(proj.tx, proj.ty, it.x, it.y) < 0.8f }
                if (alvoU != null) {
                    alvoU.hp -= proj.dano
                } else {
                    val alvoP = predios.firstOrNull { it.isJogador != proj.isJogador && dist(proj.tx, proj.ty, it.gx + 1f, it.gy + 1f) < 1.5f }
                    if (alvoP != null) alvoP.hp -= proj.dano
                }
                projeteisRemover.add(proj)
            } else {
                val vel = 12f * dt
                proj.x += (dx / d) * vel
                proj.y += (dy / d) * vel
            }
        }
        projeteis.removeAll(projeteisRemover)

        // Remover Recursos Esgotados
        recursos.removeAll { it.quantidade <= 0 }

        // Atualizar Inteligência Artificial Inimiga
        atualizarIA(dt)
    }

    private fun processarColetaAldeao(u: Unidade, dt: Float) {
        val rec = u.alvoRecurso ?: return
        if (rec.quantidade <= 0) {
            u.alvoRecurso = recursos
                .filter { it.tipo == rec.tipo && it.quantidade > 0 }
                .minByOrNull { dist(u.x, u.y, it.gx + 0.5f, it.gy + 0.5f) }
            return
        }

        val centro = predios
            .filter { it.isJogador == u.isJogador && it.tipo == TipoPredio.CENTRO_VILA }
            .minByOrNull { dist(u.x, u.y, it.gx + 1f, it.gy + 1f) }

        if (u.cargaAtual >= 10) {
            if (centro != null) {
                val cx = centro.gx + 1f
                val cy = centro.gy + 1f
                if (dist(u.x, u.y, cx, cy) <= 2.2f) {
                    u.caminho.clear()
                    if (u.isJogador) {
                        when (u.tipoCarga) {
                            TipoRecurso.ARVORE -> madeira += u.cargaAtual
                            TipoRecurso.ARBUSTO, TipoRecurso.FAZENDA -> comida += u.cargaAtual
                            TipoRecurso.MINA_OURO -> ouro += u.cargaAtual
                        }
                    } else {
                        when (u.tipoCarga) {
                            TipoRecurso.ARVORE -> iaMadeira += u.cargaAtual
                            TipoRecurso.ARBUSTO, TipoRecurso.FAZENDA -> iaComida += u.cargaAtual
                            TipoRecurso.MINA_OURO -> iaOuro += u.cargaAtual
                        }
                    }
                    u.cargaAtual = 0
                } else if (u.caminho.isEmpty()) {
                    moverUnidadePara(u, cx, cy)
                }
            }
        } else {
            val rx = rec.gx + 0.5f
            val ry = rec.gy + 0.5f
            if (dist(u.x, u.y, rx, ry) <= 1.5f) {
                u.caminho.clear()
                u.timerColeta += dt
                if (u.timerColeta >= 0.8f) {
                    u.timerColeta = 0f
                    val coletado = min(2, rec.quantidade)
                    rec.quantidade -= coletado
                    u.cargaAtual += coletado
                    u.tipoCarga = rec.tipo
                }
            } else if (u.caminho.isEmpty()) {
                moverUnidadePara(u, rx, ry)
            }
        }
    }

    private fun atualizarIA(dt: Float) {
        iaTimer += dt
        if (iaTimer < 2.5f) return
        iaTimer = 0f

        for (u in unidades.filter { !it.isJogador && it.tipo == TipoUnidade.ALDEAO && it.alvoRecurso == null }) {
            val rec = recursos.minByOrNull { dist(u.x, u.y, it.gx + 0.5f, it.gy + 0.5f) }
            if (rec != null) u.alvoRecurso = rec
        }

        if (predios.none { !it.isJogador && it.tipo == TipoPredio.QUARTEL } && iaMadeira >= 100) {
            iaMadeira -= 100
            adicionarPredio(Predio(TipoPredio.QUARTEL, 28, 32, false, 600, 600))
        }

        val quartelIA = predios.firstOrNull { !it.isJogador && it.tipo == TipoPredio.QUARTEL }
        if (quartelIA != null && iaComida >= 60 && iaOuro >= 20) {
            iaComida -= 60
            iaOuro -= 20
            adicionarUnidade(Unidade(TipoUnidade.SOLDADO, quartelIA.gx - 0.5f, quartelIA.gy + 1f, false, 60, 60))
        }

        val soldadosIA = unidades.filter { !it.isJogador && it.tipo != TipoUnidade.ALDEAO }
        if (soldadosIA.size >= 4) {
            val alvoJogador = predios.firstOrNull { it.isJogador }
            if (alvoJogador != null) {
                for (s in soldadosIA) {
                    if (s.alvoPredio == null && s.alvoUnidade == null) {
                        s.alvoPredio = alvoJogador
                    }
                }
            }
        }
    }

    private fun draw() {
        if (!holder.surface.isValid) return
        val canvas = holder.lockCanvas() ?: return

        try {
            canvas.drawColor(Color.rgb(25, 35, 25))

            if (camX == 0f && camY == 0f) {
                camX = width / 2f
                camY = 120f
            }

            desenharMapa(canvas)
            desenharRecursos(canvas)
            desenharPredios(canvas)
            desenharUnidades(canvas)
            desenharProjeteis(canvas)
            desenharPreviewConstrucao(canvas)
            desenharHud(canvas)
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    private fun isoToScreen(gx: Float, gy: Float): PointF {
        val tw = baseTileW * zoom
        val th = baseTileH * zoom
        val sx = camX + (gx - gy) * (tw / 2f)
        val sy = camY + (gx + gy) * (th / 2f)
        return PointF(sx, sy)
    }

    private fun screenToIso(sx: Float, sy: Float): PointF {
        val tw = baseTileW * zoom
        val th = baseTileH * zoom
        val adjX = sx - camX
        val adjY = sy - camY
        val gx = (adjX / (tw / 2f) + adjY / (th / 2f)) / 2f
        val gy = (adjY / (th / 2f) - adjX / (tw / 2f)) / 2f
        return PointF(gx, gy)
    }

    private fun desenharMapa(canvas: Canvas) {
        val path = Path()
        for (x in 0 until mapCols) {
            for (y in 0 until mapRows) {
                val p1 = isoToScreen(x.toFloat(), y.toFloat())
                if (p1.x < -150f || p1.x > width + 150f || p1.y < -150f || p1.y > height + 150f) continue

                val p2 = isoToScreen((x + 1).toFloat(), y.toFloat())
                val p3 = isoToScreen((x + 1).toFloat(), (y + 1).toFloat())
                val p4 = isoToScreen(x.toFloat(), (y + 1).toFloat())

                path.reset()
                path.moveTo(p1.x, p1.y)
                path.lineTo(p2.x, p2.y)
                path.lineTo(p3.x, p3.y)
                path.lineTo(p4.x, p4.y)
                path.close()

                paint.style = Paint.Style.FILL
                paint.color = if ((x + y) % 2 == 0) Color.rgb(66, 128, 56) else Color.rgb(60, 120, 50)
                canvas.drawPath(path, paint)

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 1f
                paint.color = Color.argb(35, 0, 0, 0)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun desenharRecursos(canvas: Canvas) {
        for (r in recursos) {
            val pos = isoToScreen(r.gx + 0.5f, r.gy + 0.5f)
            if (pos.x < -150f || pos.x > width + 150f || pos.y < -150f || pos.y > height + 150f) continue

            val spriteKey = when (r.tipo) {
                TipoRecurso.ARVORE -> "arvore"
                TipoRecurso.MINA_OURO -> "mina_ouro"
                TipoRecurso.FAZENDA -> "fazenda"
                TipoRecurso.ARBUSTO -> "arbusto"
            }

            val bmp = spriteManager.getSprite(spriteKey)
            if (bmp != null) {
                val w = 84f * zoom
                val h = 84f * zoom
                val dst = RectF(pos.x - w / 2f, pos.y - h * 0.75f, pos.x + w / 2f, pos.y + h * 0.25f)
                canvas.drawBitmap(bmp, null, dst, null)
            } else {
                paint.style = Paint.Style.FILL
                when (r.tipo) {
                    TipoRecurso.ARVORE -> {
                        paint.color = Color.rgb(101, 67, 33)
                        canvas.drawRect(pos.x - 5f * zoom, pos.y - 20f * zoom, pos.x + 5f * zoom, pos.y, paint)
                        paint.color = Color.rgb(28, 95, 32)
                        canvas.drawCircle(pos.x, pos.y - 32f * zoom, 22f * zoom, paint)
                    }
                    TipoRecurso.ARBUSTO -> {
                        paint.color = Color.rgb(45, 130, 50)
                        canvas.drawCircle(pos.x, pos.y - 10f * zoom, 16f * zoom, paint)
                        paint.color = Color.rgb(210, 40, 40)
                        canvas.drawCircle(pos.x - 5f * zoom, pos.y - 12f * zoom, 3f * zoom, paint)
                        canvas.drawCircle(pos.x + 6f * zoom, pos.y - 8f * zoom, 3f * zoom, paint)
                    }
                    TipoRecurso.MINA_OURO -> {
                        paint.color = Color.rgb(218, 165, 32)
                        canvas.drawCircle(pos.x, pos.y - 12f * zoom, 20f * zoom, paint)
                    }
                    TipoRecurso.FAZENDA -> {
                        paint.color = Color.rgb(184, 134, 11)
                        canvas.drawCircle(pos.x, pos.y - 4f * zoom, 24f * zoom, paint)
                    }
                }
            }
        }
    }

    private fun desenharPredios(canvas: Canvas) {
        for (p in predios) {
            val cx = p.gx + p.tamanho / 2f
            val cy = p.gy + p.tamanho / 2f
            val pos = isoToScreen(cx, cy)
            if (pos.x < -250f || pos.x > width + 250f || pos.y < -250f || pos.y > height + 250f) continue

            if (p == predioSelecionado) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f * zoom
                paint.color = Color.YELLOW
                canvas.drawCircle(pos.x, pos.y, 48f * zoom * p.tamanho, paint)
            }

            val spriteKey = when (p.tipo) {
                TipoPredio.CENTRO_VILA -> "centro_vila"
                TipoPredio.QUARTEL -> "quartel"
                TipoPredio.CASA -> "casa"
                TipoPredio.TORRE -> "torre"
                TipoPredio.FAZENDA -> "fazenda"
            }

            val bmp = spriteManager.getSprite(spriteKey)
            if (bmp != null) {
                val size = (70f * p.tamanho) * zoom
                val dst = RectF(pos.x - size / 2f, pos.y - size * 0.72f, pos.x + size / 2f, pos.y + size * 0.28f)
                canvas.drawBitmap(bmp, null, dst, null)
            } else {
                desenharPredioIso(canvas, p, pos)
            }

            desenharBarraVida(canvas, pos.x, pos.y - (50f * p.tamanho) * zoom, 60f * zoom, p.hp, p.hpMax, p.isJogador)
        }
    }

    private fun desenharPredioIso(canvas: Canvas, p: Predio, pos: PointF) {
        val corBase = if (p.isJogador) Color.rgb(40, 100, 210) else Color.rgb(200, 45, 45)
        val corTelhado = if (p.isJogador) Color.rgb(25, 70, 165) else Color.rgb(155, 25, 25)
        val w = (38f * p.tamanho) * zoom
        val h = (26f * p.tamanho) * zoom

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(185, 175, 155)
        canvas.drawRect(pos.x - w, pos.y - h, pos.x + w, pos.y + h * 0.4f, paint)

        paint.color = corTelhado
        val telhado = Path().apply {
            moveTo(pos.x, pos.y - h * 1.8f)
            lineTo(pos.x + w * 1.1f, pos.y - h)
            lineTo(pos.x - w * 1.1f, pos.y - h)
            close()
        }
        canvas.drawPath(telhado, paint)

        paint.color = corBase
        canvas.drawRect(pos.x - 6f * zoom, pos.y - h * 2.2f, pos.x + 10f * zoom, pos.y - h * 1.8f, paint)
    }

    private fun desenharUnidades(canvas: Canvas) {
        for (u in unidades) {
            val pos = isoToScreen(u.x, u.y)
            if (pos.x < -100f || pos.x > width + 100f || pos.y < -100f || pos.y > height + 100f) continue

            if (u == unidadeSelecionada) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.5f * zoom
                paint.color = Color.GREEN
                canvas.drawOval(pos.x - 18f * zoom, pos.y - 9f * zoom, pos.x + 18f * zoom, pos.y + 9f * zoom, paint)
            }

            val spriteKey = when (u.tipo) {
                TipoUnidade.ALDEAO -> "aldeao"
                TipoUnidade.SOLDADO -> "soldado"
                TipoUnidade.ARQUEIRO -> "arqueiro"
            }

            val bmp = spriteManager.getSprite(spriteKey)
            if (bmp != null) {
                val size = 56f * zoom
                val dst = RectF(pos.x - size / 2f, pos.y - size * 0.85f, pos.x + size / 2f, pos.y + size * 0.15f)
                canvas.drawBitmap(bmp, null, dst, null)
            } else {
                paint.style = Paint.Style.FILL
                paint.color = if (u.isJogador) Color.rgb(50, 130, 240) else Color.rgb(230, 50, 50)
                canvas.drawCircle(pos.x, pos.y - 14f * zoom, 11f * zoom, paint)

                paint.color = Color.rgb(245, 210, 175)
                canvas.drawCircle(pos.x, pos.y - 28f * zoom, 7f * zoom, paint)
            }

            desenharBarraVida(canvas, pos.x, pos.y - 42f * zoom, 28f * zoom, u.hp, u.hpMax, u.isJogador)
        }
    }

    private fun desenharProjeteis(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        for (proj in projeteis) {
            val pos = isoToScreen(proj.x, proj.y)
            canvas.drawCircle(pos.x, pos.y - 15f * zoom, 4f * zoom, paint)
        }
    }

    private fun desenharPreviewConstrucao(canvas: Canvas) {
        val tipo = modoConstrucao ?: return
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(180, 0, 0, 0)
        canvas.drawRect(width / 2f - 240f, 110f, width / 2f + 240f, 165f, paint)
        paint.color = Color.YELLOW
        paint.textSize = 30f
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("Toque no mapa para construir: ${tipo.nome}", width / 2f, 147f, paint)
    }

    private fun desenharBarraVida(canvas: Canvas, x: Float, y: Float, largura: Float, hp: Int, hpMax: Int, isJogador: Boolean) {
        val pct = (hp.toFloat() / hpMax.toFloat()).coerceIn(0f, 1f)
        paint.style = Paint.Style.FILL
        paint.color = Color.DKGRAY
        canvas.drawRect(x - largura / 2f, y, x + largura / 2f, y + 6f, paint)
        paint.color = if (isJogador) Color.GREEN else Color.RED
        canvas.drawRect(x - largura / 2f, y, x - largura / 2f + largura * pct, y + 6f, paint)
    }

    private fun desenharHud(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(215, 25, 20, 15)
        canvas.drawRect(0f, 0f, width.toFloat(), 90f, paint)

        paint.color = Color.WHITE
        paint.textSize = 30f
        paint.textAlign = Paint.Align.LEFT
        val textoRecursos = "Comida: $comida   Madeira: $madeira   Ouro: $ouro   Pop: $popAtual/$popMax"
        canvas.drawText(textoRecursos, 25f, 56f, paint)

        if (avisoTimer > 0f) {
            paint.color = Color.rgb(255, 90, 90)
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(mensagemAviso, width / 2f, 195f, paint)
        }

        val mmSize = 210f
        minimapaRect.set(width - mmSize - 20f, height - mmSize - 20f, width - 20f, height - 20f)
        paint.color = Color.argb(220, 20, 45, 20)
        canvas.drawRect(minimapaRect, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.rgb(180, 145, 75)
        canvas.drawRect(minimapaRect, paint)

        paint.style = Paint.Style.FILL
        for (r in recursos) {
            val mx = minimapaRect.left + (r.gx / mapCols.toFloat()) * mmSize
            val my = minimapaRect.top + (r.gy / mapRows.toFloat()) * mmSize
            paint.color = if (r.tipo == TipoRecurso.MINA_OURO) Color.YELLOW else Color.rgb(40, 160, 40)
            canvas.drawCircle(mx, my, 3f, paint)
        }
        for (p in predios) {
            val mx = minimapaRect.left + (p.gx / mapCols.toFloat()) * mmSize
            val my = minimapaRect.top + (p.gy / mapRows.toFloat()) * mmSize
            paint.color = if (p.isJogador) Color.CYAN else Color.RED
            canvas.drawRect(mx - 4f, my - 4f, mx + 4f, my + 4f, paint)
        }
        for (u in unidades) {
            val mx = minimapaRect.left + (u.x / mapCols.toFloat()) * mmSize
            val my = minimapaRect.top + (u.y / mapRows.toFloat()) * mmSize
            paint.color = if (u.isJogador) Color.BLUE else Color.MAGENTA
            canvas.drawCircle(mx, my, 2.5f, paint)
        }

        botoesHud.clear()
        var bx = 20f
        val by = height - 115f
        val bw = 185f
        val bh = 95f

        adicionarBotaoHud("Aldeão\nLivre", "ALDEAO_LIVRE", bx, by, bw, bh)
        bx += bw + 12f

        if (unidadeSelecionada?.tipo == TipoUnidade.ALDEAO) {
            adicionarBotaoHud("Casa\n30M", "BUILD_CASA", bx, by, bw, bh)
            bx += bw + 12f
            adicionarBotaoHud("Quartel\n100M", "BUILD_QUARTEL", bx, by, bw, bh)
            bx += bw + 12f
            adicionarBotaoHud("Torre\n80M/40O", "BUILD_TORRE", bx, by, bw, bh)
            bx += bw + 12f
            adicionarBotaoHud("Fazenda\n50M", "BUILD_FAZENDA", bx, by, bw, bh)
        } else if (predioSelecionado?.isJogador == true) {
            when (predioSelecionado!!.tipo) {
                TipoPredio.CENTRO_VILA -> {
                    adicionarBotaoHud("Aldeão\n50C", "TREINAR_ALDEAO", bx, by, bw, bh)
                }
                TipoPredio.QUARTEL -> {
                    adicionarBotaoHud("Soldado\n60C/20O", "TREINAR_SOLDADO", bx, by, bw, bh)
                    bx += bw + 12f
                    adicionarBotaoHud("Arqueiro\n40M/45O", "TREINAR_ARQUEIRO", bx, by, bw, bh)
                }
                else -> {}
            }
        }

        for (b in botoesHud) {
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(65, 45, 28)
            canvas.drawRoundRect(b.rect, 12f, 12f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = Color.rgb(200, 165, 85)
            canvas.drawRoundRect(b.rect, 12f, 12f, paint)

            paint.style = Paint.Style.FILL
            paint.color = Color.WHITE
            paint.textSize = 24f
            paint.textAlign = Paint.Align.CENTER
            val linhas = b.texto.split("\n")
            canvas.drawText(linhas[0], b.rect.centerX(), b.rect.centerY() - 6f, paint)
            if (linhas.size > 1) {
                paint.color = Color.rgb(255, 220, 120)
                canvas.drawText(linhas[1], b.rect.centerX(), b.rect.centerY() + 24f, paint)
            }
        }
    }

    private fun adicionarBotaoHud(texto: String, acao: String, x: Float, y: Float, w: Float, h: Float) {
        botoesHud.add(BotaoHud(texto, acao, RectF(x, y, x + w, y + h)))
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastTouchX = event.x
                lastTouchY = event.y
                isDragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress) {
                    val dx = event.x - lastTouchX
                    val dy = event.y - lastTouchY
                    if (hypot(event.x - downX, event.y - downY) > 15f) {
                        isDragging = true
                    }
                    if (isDragging) {
                        camX += dx
                        camY += dy
                    }
                    lastTouchX = event.x
                    lastTouchY = event.y
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!isDragging && !scaleDetector.isInProgress) {
                    processarClique(event.x, event.y)
                }
            }
        }
        return true
    }

    private fun processarClique(sx: Float, sy: Float) {
        if (minimapaRect.contains(sx, sy)) {
            val gx = ((sx - minimapaRect.left) / minimapaRect.width()) * mapCols
            val gy = ((sy - minimapaRect.top) / minimapaRect.height()) * mapRows
            val tw = baseTileW * zoom
            val th = baseTileH * zoom
            camX = width / 2f - (gx - gy) * (tw / 2f)
            camY = height / 2f - (gx + gy) * (th / 2f)
            return
        }

        for (b in botoesHud) {
            if (b.rect.contains(sx, sy)) {
                executarAcaoHud(b.acao)
                return
            }
        }

        val iso = screenToIso(sx, sy)
        val gx = iso.x.toInt()
        val gy = iso.y.toInt()
        if (gx !in 0 until mapCols || gy !in 0 until mapRows) return

        if (modoConstrucao != null) {
            construirNoLocal(modoConstrucao!!, gx, gy)
            modoConstrucao = null
            return
        }

        val uClicada = unidades.firstOrNull { it.isJogador && dist(iso.x, iso.y, it.x, it.y) < 0.9f }
        if (uClicada != null) {
            unidadeSelecionada = uClicada
            predioSelecionado = null
            return
        }

        val pClicado = predios.firstOrNull {
            it.isJogador && gx in it.gx until (it.gx + it.tamanho) && gy in it.gy until (it.gy + it.tamanho)
        }
        if (pClicado != null) {
            predioSelecionado = pClicado
            unidadeSelecionada = null
            return
        }

        val uSel = unidadeSelecionada
        if (uSel != null) {
            val inimigoU = unidades.firstOrNull { !it.isJogador && dist(iso.x, iso.y, it.x, it.y) < 1.1f }
            if (inimigoU != null) {
                uSel.alvoUnidade = inimigoU
                uSel.alvoPredio = null
                uSel.alvoRecurso = null
                return
            }

            val inimigoP = predios.firstOrNull {
                !it.isJogador && gx in it.gx until (it.gx + it.tamanho) && gy in it.gy until (it.gy + it.tamanho)
            }
            if (inimigoP != null) {
                uSel.alvoPredio = inimigoP
                uSel.alvoUnidade = null
                uSel.alvoRecurso = null
                return
            }

            if (uSel.tipo == TipoUnidade.ALDEAO) {
                val rec = recursos.firstOrNull { it.gx == gx && it.gy == gy }
                if (rec != null) {
                    uSel.alvoRecurso = rec
                    uSel.alvoUnidade = null
                    uSel.alvoPredio = null
                    return
                }
            }

            uSel.alvoUnidade = null
            uSel.alvoPredio = null
            uSel.alvoRecurso = null
            moverUnidadePara(uSel, iso.x, iso.y)
        }
    }

    private fun executarAcaoHud(acao: String) {
        when (acao) {
            "ALDEAO_LIVRE" -> {
                val livre = unidades.firstOrNull {
                    it.isJogador && it.tipo == TipoUnidade.ALDEAO && it.alvoRecurso == null && it.caminho.isEmpty()
                }
                if (livre != null) {
                    unidadeSelecionada = livre
                    predioSelecionado = null
                    val tw = baseTileW * zoom
                    val th = baseTileH * zoom
                    camX = width / 2f - (livre.x - livre.y) * (tw / 2f)
                    camY = height / 2f - (livre.x + livre.y) * (th / 2f)
                } else {
                    mostrarAviso("Nenhum aldeão livre!")
                }
            }
            "BUILD_CASA" -> {
                if (madeira >= 30) modoConstrucao = TipoPredio.CASA else mostrarAviso("Precisa de 30 Madeira")
            }
            "BUILD_QUARTEL" -> {
                if (madeira >= 100) modoConstrucao = TipoPredio.QUARTEL else mostrarAviso("Precisa de 100 Madeira")
            }
            "BUILD_TORRE" -> {
                if (madeira >= 80 && ouro >= 40) modoConstrucao = TipoPredio.TORRE else mostrarAviso("Precisa de 80 Madeira e 40 Ouro")
            }
            "BUILD_FAZENDA" -> {
                if (madeira >= 50) modoConstrucao = TipoPredio.FAZENDA else mostrarAviso("Precisa de 50 Madeira")
            }
            "TREINAR_ALDEAO" -> {
                if (popAtual >= popMax) {
                    mostrarAviso("Construa mais Casas!")
                } else if (comida >= 50) {
                    comida -= 50
                    val p = predioSelecionado ?: return
                    adicionarUnidade(Unidade(TipoUnidade.ALDEAO, p.gx + 2.2f, p.gy + 1.5f, true, 40, 40))
                    atualizarPopulacao()
                } else {
                    mostrarAviso("Precisa de 50 Comida")
                }
            }
            "TREINAR_SOLDADO" -> {
                if (popAtual >= popMax) {
                    mostrarAviso("Construa mais Casas!")
                } else if (comida >= 60 && ouro >= 20) {
                    comida -= 60
                    ouro -= 20
                    val p = predioSelecionado ?: return
                    adicionarUnidade(Unidade(TipoUnidade.SOLDADO, p.gx + 2.2f, p.gy + 1.5f, true, 70, 70))
                    atualizarPopulacao()
                } else {
                    mostrarAviso("Precisa de 60 Comida e 20 Ouro")
                }
            }
            "TREINAR_ARQUEIRO" -> {
                if (popAtual >= popMax) {
                    mostrarAviso("Construa mais Casas!")
                } else if (madeira >= 40 && ouro >= 45) {
                    madeira -= 40
                    ouro -= 45
                    val p = predioSelecionado ?: return
                    adicionarUnidade(Unidade(TipoUnidade.ARQUEIRO, p.gx + 2.2f, p.gy + 1.5f, true, 45, 45))
                    atualizarPopulacao()
                } else {
                    mostrarAviso("Precisa de 40 Madeira e 45 Ouro")
                }
            }
        }
    }
    private fun construirNoLocal(tipo: TipoPredio, gx: Int, gy: Int) {
        if (tipo == TipoPredio.FAZENDA) {
            if (grid[gx][gy] != 0) {
                mostrarAviso("Local ocupado!")
                return
            }
            madeira -= 50
            val fazenda = Recurso(TipoRecurso.FAZENDA, gx, gy, 250)
            recursos.add(fazenda)
            unidadeSelecionada?.alvoRecurso = fazenda
            return
        }

        val tam = tipo.tamanho
        if (gx + tam > mapCols || gy + tam > mapRows) {
            mostrarAviso("Fora do mapa!")
            return
        }
        for (x in gx until gx + tam) {
            for (y in gy until gy + tam) {
                if (grid[x][y] != 0) {
                    mostrarAviso("Terreno bloqueado!")
                    return
                }
            }
        }

        when (tipo) {
            TipoPredio.CASA -> {
                madeira -= 30
                adicionarPredio(Predio(TipoPredio.CASA, gx, gy, true, 300, 300))
            }
            TipoPredio.QUARTEL -> {
                madeira -= 100
                adicionarPredio(Predio(TipoPredio.QUARTEL, gx, gy, true, 650, 650))
            }
            TipoPredio.TORRE -> {
                madeira -= 80
                ouro -= 40
                adicionarPredio(Predio(TipoPredio.TORRE, gx, gy, true, 550, 550))
            }
            else -> {}
        }
        atualizarPopulacao()
    }

    private fun adicionarPredio(p: Predio) {
        predios.add(p)
        for (x in p.gx until (p.gx + p.tamanho).coerceAtMost(mapCols)) {
            for (y in p.gy until (p.gy + p.tamanho).coerceAtMost(mapRows)) {
                grid[x][y] = 1
            }
        }
    }

    private fun liberarGridPredio(p: Predio) {
        for (x in p.gx until (p.gx + p.tamanho).coerceAtMost(mapCols)) {
            for (y in p.gy until (p.gy + p.tamanho).coerceAtMost(mapRows)) {
                grid[x][y] = 0
            }
        }
    }

    private fun adicionarUnidade(u: Unidade) {
        unidades.add(u)
    }

    private fun atualizarPopulacao() {
        popAtual = unidades.count { it.isJogador }
        val casas = predios.count { it.isJogador && it.tipo == TipoPredio.CASA }
        val centros = predios.count { it.isJogador && it.tipo == TipoPredio.CENTRO_VILA }
        popMax = (centros * 5) + (casas * 5)
    }

    private fun mostrarAviso(texto: String) {
        mensagemAviso = texto
        avisoTimer = 2.5f
    }

    private fun moverUnidadePara(u: Unidade, destX: Float, destY: Float) {
        val startX = u.x.toInt().coerceIn(0, mapCols - 1)
        val startY = u.y.toInt().coerceIn(0, mapRows - 1)
        val goalX = destX.toInt().coerceIn(0, mapCols - 1)
        val goalY = destY.toInt().coerceIn(0, mapRows - 1)

        val caminhoTiles = calcularAStar(startX, startY, goalX, goalY)
        u.caminho.clear()
        for (t in caminhoTiles) {
            u.caminho.add(Pair(t.first + 0.5f, t.second + 0.5f))
        }
    }

    private fun calcularAStar(sx: Int, sy: Int, gx: Int, gy: Int): List<Pair<Int, Int>> {
        val open = PriorityQueue<NoAStar>(compareBy { it.f })
        val closed = Array(mapCols) { BooleanArray(mapRows) }
        open.add(NoAStar(sx, sy, 0f, hypot((gx - sx).toFloat(), (gy - sy).toFloat()), null))

        var iteracoes = 0
        while (open.isNotEmpty() && iteracoes < 800) {
            iteracoes++
            val atual = open.poll() ?: break
            if (atual.x == gx && atual.y == gy) {
                val lista = mutableListOf<Pair<Int, Int>>()
                var curr: NoAStar? = atual
                while (curr != null) {
                    lista.add(0, Pair(curr.x, curr.y))
                    curr = curr.pai
                }
                return lista
            }
            closed[atual.x][atual.y] = true

            for (dx in -1..1) {
                for (dy in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = atual.x + dx
                    val ny = atual.y + dy
                    if (nx !in 0 until mapCols || ny !in 0 until mapRows) continue
                    if (closed[nx][ny]) continue
                    if (grid[nx][ny] == 1 && !(nx == gx && ny == gy)) continue

                    val custo = if (dx != 0 && dy != 0) 1.41f else 1.0f
                    val gNovo = atual.g + custo
                    val hNovo = hypot((gx - nx).toFloat(), (gy - ny).toFloat())
                    open.add(NoAStar(nx, ny, gNovo, gNovo + hNovo, atual))
                }
            }
        }
        return listOf(Pair(gx, gy))
    }

    private fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        return hypot(x2 - x1, y2 - y1)
    }

    fun resume() {
        isPlaying = true
        thread = Thread(this)
        thread?.start()
    }

    fun pause() {
        isPlaying = false
        try {
            thread?.join()
        } catch (e: InterruptedException) {
            e.printStackTrace()
        }
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom = (zoom * detector.scaleFactor).coerceIn(0.45f, 2.2f)
            return true
        }
    }

    private class SpriteManager(private val context: Context) {
        private val cache = mutableMapOf<String, Bitmap?>()

        fun getSprite(nome: String): Bitmap? {
            if (cache.containsKey(nome)) return cache[nome]
            val resId = context.resources.getIdentifier(nome, "drawable", context.packageName)
            if (resId == 0) {
                cache[nome] = null
                return null
            }
            val original = BitmapFactory.decodeResource(context.resources, resId) ?: run {
                cache[nome] = null
                return null
            }
            val limpo = removerFundoBranco(original)
            cache[nome] = limpo
            return limpo
        }

        private fun removerFundoBranco(src: Bitmap): Bitmap {
            val w = src.width
            val h = src.height
            val pixels = IntArray(w * h)
            src.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val c = pixels[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                if (r > 235 && g > 235 && b > 235) {
                    pixels[i] = Color.TRANSPARENT
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        }
    }

    private enum class TipoRecurso { ARVORE, ARBUSTO, MINA_OURO, FAZENDA }

    private enum class TipoPredio(val nome: String, val tamanho: Int) {
        CENTRO_VILA("Centro da Vila", 2),
        QUARTEL("Quartel", 2),
        CASA("Casa", 1),
        TORRE("Torre de Vigia", 1),
        FAZENDA("Fazenda", 1)
    }

    private enum class TipoUnidade { ALDEAO, SOLDADO, ARQUEIRO }

    private data class Recurso(
        val tipo: TipoRecurso,
        val gx: Int,
        val gy: Int,
        var quantidade: Int
    )

    private data class Predio(
        val tipo: TipoPredio,
        val gx: Int,
        val gy: Int,
        val isJogador: Boolean,
        var hp: Int,
        val hpMax: Int,val tamanho: Int = tipo.tamanho,

        var cooldownAtaque: Float = 0f
    )

    private data class Unidade(
        val tipo: TipoUnidade,
        var x: Float,
        var y: Float,
        val isJogador: Boolean,
        var hp: Int,
        val hpMax: Int,
        val velocidade: Float = if (tipo == TipoUnidade.ALDEAO) 2.2f else 2.5f,
        val dano: Int = when (tipo) {
            TipoUnidade.ALDEAO -> 3
            TipoUnidade.SOLDADO -> 12
            TipoUnidade.ARQUEIRO -> 9
        },
        val alcance: Float = if (tipo == TipoUnidade.ARQUEIRO) 4.5f else 1.2f,
        var cooldownAtaque: Float = 0f,
        var alvoRecurso: Recurso? = null,
        var alvoUnidade: Unidade? = null,
        var alvoPredio: Predio? = null,
        var cargaAtual: Int = 0,
        var tipoCarga: TipoRecurso = TipoRecurso.ARVORE,
        var timerColeta: Float = 0f,
        val caminho: MutableList<Pair<Float, Float>> = mutableListOf()
    )

    private data class Projetil(
        var x: Float,
        var y: Float,
        val tx: Float,
        val ty: Float,
        val dano: Int,
        val isJogador: Boolean
    )

    private data class BotaoHud(
        val texto: String,
        val acao: String,
        val rect: RectF
    )

    private data class NoAStar(
        val x: Int,
        val y: Int,
        val g: Float,
        val f: Float,
        val pai: NoAStar?
    )
}
