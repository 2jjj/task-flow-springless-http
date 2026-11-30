# Gerenciador de Tarefas (HTTP) em Java 21

## O que é
Um gerenciador de tarefas via API HTTP usando apenas `com.sun.net.httpserver`. Ele mantém as tarefas em memória (sem banco), e expõe endpoints para criar, listar, marcar como concluída e remover.

## Por que existe
Para resolver um problema bem direto: gerenciar uma lista de tarefas com operações mínimas e verificáveis via requisições HTTP, sem dependências externas.

## Como rodar
Requisitos: Java 21.

Build:
```bash
javac -d out src/Main.java
```

Execução:
```bash
java -cp out Main
```

Servidor escutando em `http://localhost:8080`.

Exemplos (curl):
- Criar tarefa:
```bash
curl -s -X POST http://localhost:8080/tasks -H 'Content-Type: application/json' -d '{"title":"Estudar TypeScript"}'
```
- Listar:
```bash
curl -s http://localhost:8080/tasks
```
- Marcar como concluída:
```bash
curl -s -X PUT http://localhost:8080/tasks/1 -H 'Content-Type: application/json' -d '{"done":true}'
```
- Remover:
```bash
curl -s -X DELETE http://localhost:8080/tasks/1
```

## Como funciona
- `POST /tasks`: recebe `{ "title": "..." }` e cria uma tarefa.
- `GET /tasks`: retorna a lista em JSON.
- `PUT /tasks/{id}`: recebe `{ "done": true|false }` e atualiza o status.
- `DELETE /tasks/{id}`: remove a tarefa.

A serialização/deserialização é feita com JSON simples por parsing direto (tamanhos e formatos esperados são controlados por este próprio cliente).
