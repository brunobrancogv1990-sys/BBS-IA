# BBS IA — Checklist da Especificação Mestra (2026-12-11)

Pedido do Bruno em 2026-12-11 12:21 (America/Sao_Paulo): implementar primeiro
tudo o que está no relatório/especificação mestra, só depois enviar o APK.
Ele recusou entregar o APK da v3 antes e ampliar depois — "não quero projeto
pela metade". Este arquivo mapeia as 21 seções da especificação contra o que
a v3.0.0 já documenta (README.md / BUILD_REPORT.md, 48 arquivos Kotlin,
31 ferramentas), para nada ficar de fora e para a entrega final classificar
cada função como: implementado e testado / parcial / depende de serviço
externo ou de ação do Bruno. Conferir no código antes de afirmar qualquer item.

## Já documentado na v3.0.0 (verificar e manter)
- [ ] 1. Visão geral — agente executor, não só chatbot (ciclo function calling)
- [ ] 2. Autonomia operacional — plano, ferramentas, verificação, recuperação de falha
- [ ] 3. Controle do celular — acessibilidade opcional/desligada por padrão, com confirmação
- [ ] 4. Segundo plano — missões persistentes WorkManager + serviço em primeiro plano,
      retomada após interrupção/reinício; limites honestos: parada forçada, MIUI/bateria,
      sem internet a missão espera; backend em nuvem é código entregue, NÃO hospedado
- [ ] 5. Internet — busca DuckDuckGo sem chave, leitura de páginas, navegador no app
      (sem digitar senha, sem contornar CAPTCHA)
- [ ] 13. Documentos — arquivos texto/Markdown na pasta do app, PDF simples, compartilhar com confirmação
- [ ] 14. Memória — persistente (Room), tarefas, registro de execução
- [ ] 17. Arquitetura — modular, provedor/modelo configurável (Gemini gratuito no lugar da Groq bloqueada)
- [ ] 18. Segurança — autorização antes de ação sensível; nunca pedir/digitar senha, código ou dado bancário
- [ ] 19. Interface — painel de execução, botão Parar, tela de Missões, tela de Permissões, modo professora, voz pt-BR

## Lacunas da especificação mestra a implementar antes do APK final
- [ ] 6. Investigação judicial e consultas públicas — módulo novo
- [ ] 7. Pesquisa/inteligência digital avançada — além da busca/leitura atual
- [ ] 8. Criação de conteúdo multimídia (imagem/vídeo) — módulo novo
- [ ] 9. Desenvolvimento de software/programação dentro do app — módulo novo
- [ ] 10. Os 20 agentes especializados (pesquisador, jurídico, financeiro, investidor,
      programador, desenvolvedor Android, marketing, comercial, administrativo, documentos,
      automação, navegação, imagens, vídeos, dados, segurança, produtividade, planejamento,
      atendimento, auditoria) — hoje há um agente geral com ferramentas
- [ ] 11. Gestão financeira/comercial/investimentos — hoje só o analisador de corridas 99
- [ ] 12. Negócios e geração de renda — módulo novo
- [ ] 15. Multimodal completo — hoje: voz + visão de tela com autorização; falta o restante
- [ ] 16. Modo offline — hoje sem internet a missão espera; definir o que roda offline de verdade
- [ ] 20. Infraestrutura/escalabilidade — backend não hospedado; FCM depende de projeto Firebase do Bruno

## 21. Critérios de conclusão — evidência exigida na entrega
- [ ] Conversação + conexão real com modelo de IA demonstradas
- [ ] Memória persistente, pesquisa na internet, operação de apps autorizados
- [ ] Tarefa complexa de múltiplas etapas executada de ponta a ponta
- [ ] Continuidade em segundo plano após fechar a interface + notificação + retomada
- [ ] Relatório de execução e lista função por função (implementado/parcial/externo)
- [ ] APK instalável no Xiaomi 12S (Android 15), chave já configurada, Bruno só instala
- [ ] Nenhuma chave secreta no código/repositório público; chave só na compilação
- [ ] Não declarar completo o que não foi implementado e testado com evidência

## Fora do alcance honesto (dizer na entrega, não fingir)
- Cloud 24h com celular desligado/offline exige hospedagem na conta do Bruno.
- Push FCM exige projeto Firebase dele.
- ChatGPT: sem conexão direta (sem API/MCP/webhook); caminho é colar o link público
  do repositório no ChatGPT e trazer as orientações de volta.
