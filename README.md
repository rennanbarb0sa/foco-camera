# Foco — câmera minimalista com modos inteligentes

App Android (Kotlin + Jetpack Compose + CameraX). Nome provisório: troque em `app/src/main/res/values/strings.xml`.

## O que já faz (v0.1)

**Câmera**
- Modos: noite, retrato, dia, praia, sol e pro
  - Noite e Retrato usam os modos do próprio fabricante (Samsung) quando o aparelho libera; se não liberar, o Foco usa ajustes próprios
  - Praia: −0,7 EV e balanço de luz do dia · Sol: −0,3 EV · Pro: ISO e velocidade manuais
- Semáforo de qualidade (ponto no topo): verde = firme e nivelado, âmbar = tremendo um pouco, vermelho = tremendo muito
- Disparo inteligente: ao apertar, espera a mão firmar (até 1,2 s; 2,5 s à noite)
- Nível do horizonte (fica verde quando está reto) e grade de terços
- Dicas pela luz da cena ("Pouca luz · toque para usar noite", "Imagem lavada · limpe a lente"); tocar na dica troca o modo
- Zoom em pílulas 0,6 / 1x / 3x / 5x + pinça, toque para focar, flash
- Fotos em JPEG 100, qualidade máxima, salvas em Imagens/Foco

**Ao abrir a foto** — barra em pílula: favoritar · editar · melhorar com um toque · enviar · apagar

**Editor**
- Ajustes: luz, contraste, cor, calor + "melhorar com um toque"
- Retoque: toque em espinhas, manchas ou poeira para remover (com desfazer)
- Segure o ícone de comparar para ver a original
- Salva como cópia; a original nunca é alterada

**Enviar** — só Quick Share, WhatsApp, Instagram, Facebook e TikTok, sempre com o arquivo original.

## Gerar o APK (sem instalar nada no PC)

1. Crie um repositório novo no GitHub (ex.: `foco-camera`)
2. Envie o conteúdo desta pasta (botão "Add file" → "Upload files", arrastando tudo, inclusive a pasta `.github`)
3. Abra a aba **Actions** → "Gerar APK". Ele roda sozinho a cada envio (~5 min)
4. Ao terminar, baixe o arquivo **Foco-apk** no fim da página, extraia e instale o `.apk` no celular

## Ou pelo Android Studio

Abra a pasta no Android Studio, espere sincronizar e clique em Run com o celular conectado (depuração USB ativada).

## Limites honestos

- WhatsApp, Instagram etc. recomprimem a foto nos servidores deles. O Foco envia o original; no WhatsApp ative **HD** ou envie como **Documento** para 100%.
- Fotos acima de 4096 px no lado maior (ex.: modo 50/200 MP) são reduzidas ao editar. Fotos de 12 MP (padrão) não perdem resolução.
- O modo Noite sem a extensão do fabricante não junta várias fotos (fica para uma próxima versão).
