# J.A.R.V.I.S. Mobile — Etapa 1 (núcleo, voz e esfera holográfica)

## O que funciona nesta etapa
- Palavra "JARVIS" em segundo plano (Picovoice Porcupine, processada no aparelho, sem enviar áudio).
- Esfera holográfica 3D flutuante sobre outros apps, com os 6 estados, arrastável (toque = falar, toque longo = painel, ✕ = fechar).
- Conversa por voz em pt-BR: escuta (Google), pensa (Groq, com contexto das últimas mensagens), fala (TTS do Android).
- Visão: câmera dentro do app (CameraX); ao tocar em "Analisar" tira UMA foto, manda à IA de visão da Groq (gratuita) e o JARVIS fala a análise. A foto não é salva. O modelo de visão é editável no painel (os modelos da Groq mudam; se der erro de modelo, troque pelo atual na documentação "Images and Vision" da Groq).
- Painel com permissões, chaves, histórico (apagável) e botão "Falar agora".

## O que AINDA NÃO existe (etapas seguintes)
Abrir apps, ligações, WhatsApp/SMS, Spotify, YouTube, leitura de notificações, histórico salvo em disco (Room),
chaves no Keystore, modo econômico x disponibilidade máxima. O JARVIS avisa isso se você pedir.

## Chaves necessárias (ambas gratuitas)
1. Groq: console.groq.com -> API Keys.
2. Picovoice: console.picovoice.ai -> AccessKey (plano gratuito pessoal; confira os termos).

## Gerar o APK sem instalar nada (GitHub Actions)
1. Crie um repositório no GitHub e envie todo o conteúdo desta pasta.
2. Aba Actions -> "Build APK" -> Run workflow (ou ele roda sozinho no push).
3. Quando terminar, baixe o artefato "jarvis-apk", extraia e instale o app-debug.apk no celular.

## Gerar o APK com Android Studio
Abra a pasta -> aguarde o Gradle sincronizar -> Build > Build APK(s). Requer JDK 17 (o Studio já traz).

## Primeiro uso
Abra o app -> conceda Microfone, Notificações, "Sobrepor a outros apps" e (recomendado) sem restrição de bateria
-> cole as duas chaves -> Salvar -> Ativar assistente -> diga "JARVIS".

## Limitações reais
- O Android 14+ só permite iniciar o serviço de microfone com o app visível; por isso ative pelo botão. Depois do
  reboot é preciso abrir o app de novo (etapa 2 pode tratar isso).
- Xiaomi, Samsung, Huawei, Oppo etc. encerram apps em segundo plano: libere "autoinicialização" e bateria sem restrição.
- A câmera só pode ser usada com o app aberto: o Android bloqueia câmera em serviço de segundo plano. Por isso "JARVIS, olhe isso" por voz ainda não existe.
- Com a tela bloqueada o reconhecimento depende do fabricante.
- A voz é a do Android (pt-BR). Sotaque britânico não é possível em português; escolha uma voz masculina em
  Configurações > Texto para fala se a padrão for feminina.
- Código escrito sem acesso a um Android SDK: ainda não foi compilado nem testado em aparelho.
