# CLAUDE.md

Instruções para agentes de IA que trabalham neste repositório. Leia tudo antes de começar qualquer tarefa.

Idioma: escreva explicações e documentação em português. Nomes de código, comandos e mensagens de commit ficam em inglês.

## 1. Visão geral

**Moneypólio** é uma API REST de controle financeiro pessoal: receitas, despesas, categorias e saldo.

O nome tem duas grafias:

- **Nome de exibição:** `Moneypólio` (com acento), usado em textos e documentação.
- **Nomes técnicos:** `moneypolio` (sem acento), usado em identificadores:
  - Repositório: `moneypolio`
  - Pacote base: `com.kaikypr.moneypolio`
  - Banco de dados: `moneypolio`
  - Usuário do banco: `moneypolio_app`

É um projeto de portfólio de um estudante de Sistemas de Informação que está aprendendo backend. Por isso:

- Explique as decisões técnicas: o que foi feito e por quê.
- Trabalhe em passos pequenos e revisáveis.
- Nunca gere grandes quantidades de código sem que isso tenha sido pedido.

## 2. Estado atual

O esqueleto do projeto Spring Boot foi criado (Fase 3, primeira tarefa):

- Projeto Maven com Maven Wrapper, Java 25 e Spring Boot 4.2.x.
- Pacote base `com.kaikypr.moneypolio`, com apenas a classe `MoneypolioApplication`.
- Dependências: Spring Web, Spring Data JPA, Validation, PostgreSQL Driver e Flyway. Segurança fica para a Fase 5.
- Conexão com o banco `moneypolio` configurada por variáveis de ambiente, lidas do arquivo `.env` (modelo em `.env.example`).

**A Fase 3 (CRUD básico) está concluída.** O que existe hoje:

- **Migration:** a V1 (`V1__create_initial_schema.sql`) cria as tabelas `users`, `categories` e `transactions` conforme o [docs/database.md](docs/database.md). A próxima migration continua sendo a V2.
- **Entities:** `User`, `Category`, `Transaction` e o enum `TransactionType`, no pacote `entity`, com testes de persistência (`@DataJpaTest`).
- **Repositories:** `UserRepository`, `CategoryRepository` e `TransactionRepository`, no pacote `repository`, com testes (`@DataJpaTest`) e um teste de contrato, o `UserScopedRepositoryContractTest`.
- **Services:** `CategoryService` e `TransactionService`, no pacote `service`, com testes unitários (`CategoryServiceTest`, `TransactionServiceTest`), testes de integração (`CategoryServiceIntegrationTest`, `TransactionServiceIntegrationTest`) e um teste de contrato, o `ServiceUserIdContractTest`.
- **Exceções:** as exceções dos services e o `GlobalExceptionHandler`, que converte erros em `ProblemDetail`, no pacote `exception`.
- **DTOs:** `CategoryCreateRequest`, `CategoryRenameRequest`, `CategoryResponse`, `TransactionRequest`, `TransactionResponse` e `BalanceResponse`, no pacote `dto`.
- **Controllers:** `CategoryController`, `TransactionController` e `BalanceController`, no pacote `controller`, mais a classe `ApiHeaders` com o nome do cabeçalho `X-User-Id`. Têm testes de slice (`CategoryControllerTest`, `TransactionControllerTest`, `BalanceControllerTest`), testes de contexto inteiro (`CategoryApiIntegrationTest`, `TransactionApiIntegrationTest`) e um teste de contrato, o `ControllerUserIdHeaderContractTest`.
- **Documentação da API:** [docs/api.md](docs/api.md).

**Fase 4 (regras de negócio) em andamento.** A T1 (filtros na listagem de transações, issue #19) está concluída e trouxe:

- **Repository:** `findFilteredByUserId` no `TransactionRepository`, a consulta única da listagem, com filtros opcionais. Substituiu o método de listagem sem filtros da Fase 3.
- **Service:** o record `TransactionFilter` e o enum `TransactionSort`, no pacote `service`.
- **DTO:** `TransactionFilterRequest`, no pacote `dto`.
- **API:** os parâmetros de consulta do `GET /api/transactions` (`startDate`, `endDate`, `categoryId`, `type`, `sort` e `limit`), descritos em [docs/api.md](docs/api.md).

A T1 não criou migration.

A T2 (resumos, issue #19) está concluída e trouxe:

- **Repository:** as consultas `sumByCategoryByUserId`, `sumByMonthByUserId`, `sumByDayByUserId` e `calculateBalanceBeforeDateByUserId` no `TransactionRepository`, e os records de resultado `CategoryTotal`, `MonthlyTotal` e `DailyTotal`, no pacote `repository`.
- **Service:** `SummaryService` e os records `DatePeriod`, `MonthPeriod` e `DailySummary`, no pacote `service`.
- **DTOs:** `DatePeriodRequest`, `MonthPeriodRequest`, `CategoryTotalResponse`, `MonthlyTotalResponse` e `DailySummaryResponse`, no pacote `dto`.
- **Controller:** `SummaryController`, no pacote `controller`.
- **API:** `GET /api/summaries/by-category`, `GET /api/summaries/by-month` e `GET /api/summaries/by-day`, descritos em [docs/api.md](docs/api.md).
- **Testes:** `TransactionSummaryRepositoryTest`, `SummaryServiceTest`, `SummaryServiceIntegrationTest`, `SummaryControllerTest` e `SummaryApiIntegrationTest`.

A T2 não criou migration: a próxima continua sendo a V2, reservada para a T3.

A próxima tarefa da Fase 4 é a T3 (orçamentos). Não crie arquivos novos sem uma tarefa explícita pedindo isso.

## 3. Comandos

Pré-requisitos: JDK 25, PostgreSQL 18 rodando e um arquivo `.env` na raiz, criado a partir do `.env.example`.

| Ação | Git Bash | PowerShell |
|---|---|---|
| Ver as versões do Maven e do Java | `./mvnw -v` | `.\mvnw -v` |
| Rodar a aplicação | `./mvnw spring-boot:run` | `.\mvnw spring-boot:run` |
| Rodar os testes | `./mvnw test` | `.\mvnw test` |
| Rodar um único teste | `./mvnw test -Dtest=UserPersistenceTest` | `.\mvnw test -Dtest=UserPersistenceTest` |
| Rodar um único teste de service | `./mvnw test -Dtest=CategoryServiceTest` | `.\mvnw test -Dtest=CategoryServiceTest` |
| Rodar um único teste de controller | `./mvnw test -Dtest=CategoryControllerTest` | `.\mvnw test -Dtest=CategoryControllerTest` |
| Gerar o build | `./mvnw clean package` | `.\mvnw clean package` |

Até a Fase 6, os testes precisam do PostgreSQL ligado.

A aplicação sobe em `http://localhost:8080`. Como ainda não há cadastro de usuário, para chamar os endpoints é preciso criar um usuário direto no banco (o passo a passo está no README) e mandar o id dele no cabeçalho `X-User-Id`. Os endpoints estão em [docs/api.md](docs/api.md).

Sempre use o Maven Wrapper, nunca um `mvn` instalado no sistema.

## 4. Stack

- Java 25 (LTS)
- Spring Boot 4.2.x
- Maven, sempre via Maven Wrapper (`./mvnw`)
- PostgreSQL 18
- Flyway para migrations
- JUnit 6 (Jupiter) e Mockito para testes

Não adicione dependências que não tenham sido aprovadas pelo desenvolvedor.

## 5. Arquitetura

Arquitetura em camadas, com os pacotes:

| Pacote       | Responsabilidade                                      |
|--------------|-------------------------------------------------------|
| `controller` | Recebe requisições HTTP e devolve respostas           |
| `service`    | Regras de negócio                                     |
| `repository` | Acesso ao banco de dados                              |
| `entity`     | Entidades JPA mapeadas para tabelas                   |
| `dto`        | Objetos de entrada e saída da API                     |
| `exception`  | Exceções da aplicação e tratamento global de erros    |
| `security`   | Autenticação e autorização                            |
| `config`     | Configurações do Spring                               |

Regras:

- Controller não contém regra de negócio nem acessa o banco.
- Entities nunca são devolvidas diretamente pela API; use DTOs.
- Valores monetários usam `BigDecimal` (Java) e `NUMERIC(12,2)` (banco), nunca `double`.
- Uma migration já aplicada nunca é editada. Toda mudança no schema é feita numa nova migration, com o próximo número livre, reservado pelo Arquiteto na tarefa.
- Toda consulta a dados financeiros filtra pelo usuário autenticado. O id do usuário vem do token, nunca do corpo da requisição.
- O modelo de dados está em [docs/database.md](docs/database.md) e deve ser seguido.

### Convenções das entities

- Anotações nos campos; campos `private`; nem a classe nem os campos são `final`.
- Construtor sem argumentos `protected` + construtor público com os campos obrigatórios.
- Sem setter para `id`, `createdAt` e o usuário dono do registro.
- Relacionamentos só com `@ManyToOne(fetch = LAZY)`; sem `@OneToMany` no MVP.
- Enums com `@Enumerated(EnumType.STRING)`. Datas e horas com fuso em `Instant`; datas sem hora em `LocalDate`.
- Sem `equals`, `hashCode`, `toString` nem Lombok. Bean Validation fica nos DTOs, não nas entities.
- `@Column` espelha o SQL (`nullable`, `length`, `precision`). O `validate` não confere esses atributos, então a revisão confere.

### Convenções dos repositories

- Repositories estendem `org.springframework.data.repository.Repository<T, Long>` e declaram só os métodos usados. Nunca `JpaRepository`, `CrudRepository` ou `ListCrudRepository`.
- Em `CategoryRepository` e `TransactionRepository`, todo método de leitura tem `UserId` no nome e recebe o id do usuário autenticado.
- `save` e `delete` só recebem entities carregadas por consulta filtrada ou criadas com o usuário autenticado como dono.
- `flush()` é permitido sem `UserId`, porque não lê dados: só envia ao banco as alterações pendentes. Hoje ele existe no `CategoryRepository` e serve às reservas da renomeação e da exclusão de categoria (ver "Convenções dos services").
- Listagens têm ordenação explícita e determinística.
- Somas e agregações usam `COALESCE`, para nunca devolver `null`.
- Agregações devolvem records de resultado no pacote `repository`, como o `CategoryTotal`, preenchidos com `SELECT new`. Os valores entram por posição: a ordem do `SELECT` segue a do construtor.
- Períodos são filtrados por intervalo de datas, nunca por `YEAR()` ou `MONTH()` no `WHERE`, para permitir o uso do índice `(user_id, date)`.
- Filtros opcionais, como no `findFilteredByUserId`:
  - Uma única `@Query` JPQL, com uma condição `(:param IS NULL OR ...)` por filtro. O `user.id = :userId` é fixo, nunca opcional.
  - Parâmetros de data opcionais usam `CAST(:param AS LocalDate) IS NULL`. O PostgreSQL não consegue deduzir o tipo de um parâmetro que só aparece em `IS NULL`: sem o `CAST`, a consulta falha com `could not determine data type of parameter`. Em datas obrigatórias, como as dos resumos, o `CAST` não é necessário.
  - `Sort` e `Limit` (de `org.springframework.data.domain`) entram como parâmetros do método, e a `@Query` não tem `ORDER BY` próprio.
  - Nunca `Specification` nem `JpaSpecificationExecutor`: eles trazem `findAll` e `count`, sem filtro de usuário, e quebram o `UserScopedRepositoryContractTest`.
- O `UserScopedRepositoryContractTest` garante as duas primeiras regras e aceita o `flush()` como exceção.

### Convenções dos services

- `userId` é o primeiro parâmetro de todo método público. O service nunca descobre o usuário sozinho: quem chama passa o id do usuário autenticado. O `ServiceUserIdContractTest` garante essa regra.
- Cada método público tem `@Transactional` explícito, de `org.springframework.transaction.annotation`, e não o de `jakarta.transaction`. Nas leituras, `@Transactional(readOnly = true)`.
- Update é feito por dirty checking, sem `save`: a entity carregada pela consulta filtrada é gerenciada pelo JPA, e as alterações vão para o banco no commit.
- `save` e `delete` só recebem entities carregadas por consulta filtrada (`findByIdAndUserId`) ou criadas com o dono vindo de `UserRepository.findById(userId)`.
- "Não existe" e "é de outro usuário" dão a mesma `ResourceNotFoundException`, com a mesma mensagem, para não revelar que o id de outro usuário existe.
- Exclusão de categoria: checagem prévia (`existsByUserIdAndCategoryId`), depois `delete` e `flush()`. O `flush()` força o `DELETE` dentro do `try`; se uma transação nova entrou na categoria entre a checagem e o `DELETE`, o `ON DELETE RESTRICT` do banco recusa, e a `DataIntegrityViolationException` é convertida em `CategoryInUseException`. Essa é a reserva.
- Criação e renomeação de categoria: checagem prévia (`existsByUserIdAndNameAndType`) e reserva de duplicidade. Se outra requisição gravou o mesmo nome entre a checagem e a gravação, o `UNIQUE (user_id, name, type)` recusa, e a `DataIntegrityViolationException` é convertida em `DuplicateCategoryException`. Na criação, o `try` envolve o `save` (com ids `IDENTITY`, o `INSERT` roda no `save`); na renomeação, envolve o `flush()`, que força o `UPDATE` do dirty checking dentro do método.
- Filtros chegam num record sem dono, como o `TransactionFilter`, no mesmo espírito do `TransactionCommand`: o `userId` continua sendo um parâmetro separado.
- `Sort` e `Limit` são montados no service. A ordenação sai de um enum (`TransactionSort`), com `switch`: o nome da propriedade nunca vem do cliente. Os padrões também ficam no service: `sort` null vira `DATE` e `limit` null vira ilimitado.
- O service confia no filtro já validado no DTO. `Limit.of` com 0 ou negativo lança exceção, o que viraria um 500; por isso a validação do `limit` no DTO é obrigatória.
- Os services devolvem entities, e o controller converte para DTO. Exceção: os resumos devolvem records (`CategoryTotal`, `MonthlyTotal` e `DailySummary`), porque uma soma não é uma entity.
- Nos resumos, o banco só agrega. O `SummaryService` preenche os dias e meses vazios com zeros e acumula o saldo.
- As duas consultas do `totalsByDay` (saldo anterior e somas por dia) rodam sem `REPEATABLE READ`: uma gravação entre elas pode causar uma diferença momentânea no saldo. É uma limitação aceita no MVP.
- Todo service novo precisa ser incluído no `ServiceUserIdContractTest`, com seus métodos esperados. A lista é manual: um service esquecido fica sem a verificação do `userId`. O teste também ainda não exige `@Transactional`; as duas lacunas estão registradas na issue #24. Até lá, a revisão confere a anotação.
- Exceções são unchecked (estendem `RuntimeException`) e ficam no pacote `exception`.

### Códigos HTTP em uso

O `GlobalExceptionHandler` converte cada erro num `ProblemDetail` com este código:

| Causa                                                                  | HTTP                |
|------------------------------------------------------------------------|---------------------|
| Validação do corpo (`@Valid @RequestBody`) ou dos parâmetros de consulta (`@Valid @ModelAttribute`, incluindo valores que não convertem), com a lista `errors` | 400                 |
| Cabeçalho `X-User-Id` ausente ou não numérico; `id` da URL não numérico | 400                 |
| No corpo: JSON malformado ou valor de enum desconhecido                | 400                 |
| `ResourceNotFoundException`                                            | 404                 |
| `UserNotFoundException`                                                | 404 (401 na Fase 5) |
| Verbo HTTP não suportado na URL                                        | 405                 |
| `DuplicateCategoryException`                                           | 409                 |
| `CategoryInUseException`                                               | 409                 |
| `Content-Type` não suportado                                           | 415                 |
| `TransactionTypeMismatchException`                                     | 422                 |
| Qualquer outra exceção: `detail` genérico, sem detalhes internos       | 500                 |

Os 400 de cabeçalho e JSON, o 405 e o 415 vêm do `ResponseEntityExceptionHandler`, a classe do Spring que o `GlobalExceptionHandler` estende. O 500 registra a exceção no log e responde só `An unexpected error occurred`, para não vazar SQL nem detalhes internos.

### Convenções dos controllers e DTOs

> [!WARNING]
> **`X-User-Id` é temporário e inseguro: qualquer cliente pode se passar por outro usuário. Ele é removido na Fase 5, quando o id passa a vir do token JWT.**
>
> Hoje todo handler recebe o id do usuário como primeiro parâmetro, com `@RequestHeader(ApiHeaders.USER_ID) Long userId`, e o `ControllerUserIdHeaderContractTest` garante essa regra. Na Fase 5 esse teste vai precisar mudar junto, para exigir o id vindo do token.

- DTOs são `record`s, no pacote `dto`. Bean Validation fica nos DTOs de entrada.
- O corpo da requisição é recebido com `@Valid @RequestBody`.
- Parâmetros de consulta são agrupados num record DTO, como o `TransactionFilterRequest`, recebido com `@Valid @ModelAttribute` (anotação explícita). O record tem um método `toFilter()` que só repassa os valores, sem aplicar padrões. Nos DTOs de período (`DatePeriodRequest` e `MonthPeriodRequest`), o equivalente é o `toPeriod()`.
- Datas (`LocalDate`) em parâmetros de consulta levam `@DateTimeFormat(iso = DateTimeFormat.ISO.DATE)`. `YearMonth` dispensa a anotação, porque o padrão do Spring já é o ISO (`2026-12`).
- Regras que envolvem mais de um campo usam `@AssertTrue` num método `boolean isXxx()`, com retorno primitivo. Na lista `errors`, o campo aparece como `xxx` (`isPeriodValid()` vira `periodValid`).
- Nos resumos, o período é obrigatório (`@NotNull`) e tem limite: até 366 dias ou 24 meses. O limite fica em `isPeriodWithinLimit()`, que não acusa erro quando há valor ausente ou período invertido, para não duplicar mensagens: esses casos já são do `@NotNull` e do `isPeriodValid()`.
- Erros de conversão nos parâmetros de consulta respondem `invalid value`, porque a mensagem padrão expõe nomes de classes Java. Um erro de conversão impede a validação do record: os erros de validação só aparecem depois que ele é corrigido.
- Conversão: o DTO de resposta tem um método estático `from()` (entity → DTO); o DTO de entrada com muitos campos tem `toCommand()` (DTO → command do service, como o `TransactionCommand`).
- O `from()` só lê campos simples da entity e ids de relacionamentos. Ele roda fora da sessão JPA (`spring.jpa.open-in-view=false`), e o relacionamento `LAZY` é um proxy: só o `getId()` é seguro, porque o proxy já guarda o id.
- Códigos de sucesso: `201 Created` com cabeçalho `Location` no `POST`; `200 OK` nas leituras, no `PUT` e no `PATCH`; `204 No Content`, sem corpo, no `DELETE`.
- Erros sempre em `ProblemDetail` (`application/problem+json`), pelo `GlobalExceptionHandler`. O controller não trata exceções.
- Testes de slice (`@WebMvcTest`) mockam o service com `@MockitoBean`, de `org.springframework.test.context.bean.override.mockito`, e não com o `@MockBean`, que é o antigo.
- Testes de contexto inteiro (`@SpringBootTest` + `@AutoConfigureMockMvc`) não usam `@Transactional`: cada requisição roda na própria transação do service, como em produção. Por isso tudo o que o teste cria é apagado num `@AfterEach`, filhos antes dos pais (por causa do `ON DELETE RESTRICT`).

### Convenções dos testes

- Todo teste de soma inclui valores repetidos, para detectar um `SUM(DISTINCT ...)`, que contaria cada valor uma vez só.
- Todo parâmetro de data ou mês é testado com formatos de outros idiomas, como `12/01/26`, com `Accept-Language: en`. Eles precisam ser recusados: só o formato ISO é aceito.

## 6. Roadmap

- **Fase 3:** CRUD básico
- **Fase 4:** regras de negócio
- **Fase 5:** segurança com Spring Security e JWT
- **Fase 6:** testes, documentação, Docker e CI com GitHub Actions
- **Fase 7:** frontend
- **Fase 8:** deploy (servidor, domínio, HTTPS e backups)
- **Fase 9:** registro de transações por voz

Não antecipe fases: implemente apenas o que pertence à fase da tarefa atual.

## 7. Regras de Git

Branches:

- `main`: estável e protegida
- `develop`: integração
- `feature/*`, `fix/*`, `chore/*`: toda branch nasce da `develop`

Cada tarefa é feita num worktree próprio (um workspace do Orca), criado a partir de `origin/develop`. Não use `git switch` na pasta principal para começar uma tarefa.

Commits seguem Conventional Commits, em inglês:

- `feat`, `fix`, `refactor`, `test`, `docs`, `chore`
- Exemplo: `feat: add endpoint to create expense`

Agentes **nunca** fazem push, merge, rebase, `reset --hard` ou force push sem aprovação explícita do desenvolvedor.

Agentes nunca fazem commit diretamente na main ou na develop; trabalham sempre na branch da tarefa.

## 8. Segurança

- Nunca leia, exiba ou altere o arquivo `.env`.
- Nunca escreva senhas, tokens ou chaves no código; use variáveis de ambiente.
- Nunca rode comandos destrutivos sem aprovação.

> [!WARNING]
> **`X-User-Id` é temporário e inseguro: qualquer cliente pode se passar por outro usuário. Ele é removido na Fase 5, quando o id passa a vir do token JWT.**
>
> Nessa fase, o `ControllerUserIdHeaderContractTest`, que hoje exige o cabeçalho em todo handler, vai precisar mudar junto. Até lá, a API não deve ser exposta fora da máquina local.

## 9. Relatório ao final de cada tarefa

Ao terminar uma tarefa, entregue um relatório com estas seções:

1. **Objetivo:** o que a tarefa pedia.
2. **Arquivos criados ou modificados:** lista com os caminhos.
3. **O que foi feito:** resumo das mudanças.
4. **Testes realizados:** o que foi testado e o resultado (ou por que não houve testes).
5. **Problemas encontrados:** erros, dúvidas ou bloqueios.
6. **Decisões técnicas:** escolhas feitas e o motivo de cada uma.
7. **Próximos passos:** o que faz sentido fazer em seguida.
