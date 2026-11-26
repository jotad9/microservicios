# 🏗️ Microservices Architecture & Design

> Mirrors [`01_ARQUITECTURA.md`](./01_ARQUITECTURA.md). This English version currently covers the topics translated so far.

---

## How Spring wires an injected `RestClient` (Question 3 — RestClient)

`inventoryClient()` isn't a method you call yourself — it's a "recipe" Spring runs **once**, at application startup, to build the bean. The resulting object is stored in Spring's container and injected automatically wherever it's needed.

**How Spring wires it together:**

1. The app starts.
2. Spring runs `inventoryClient()` **once** → gets back a configured `RestClient`.
3. Spring stores it in the container under the name `"inventoryClient"`.
4. Spring sees that `OrderService` needs a `RestClient` in its constructor.
5. Since there's only **one** bean of type `RestClient`, Spring injects it there automatically — this is *"autowiring by type"*, the names don't need to match.
6. Inside `OrderService`, the `restClient` field now points to that same object.

You never write `inventoryClient()` anywhere else in the codebase: you ask for a `RestClient` through the constructor, and Spring hands you the one it already built. This is the foundation of Inversion of Control (IoC).

---

## Saga vs `@Transactional` — why isn't `@Transactional` enough? (Question 5 follow-up)

The difference is one of **scope**: one works inside a single database, the other coordinates several.

**`@Transactional`:**

```java
@Transactional
public void transfer(Account from, Account to, BigDecimal amount) {
    from.debit(amount);   // UPDATE in the same DB
    to.credit(amount);    // UPDATE in the same DB
    // If anything fails here → Spring's transaction manager does an
    // automatic ROLLBACK of EVERYTHING, because both operations live
    // in the SAME database and the SAME process.
}
```

It only works when **all the work fits inside a single database** managed by a single `DataSource`/`TransactionManager`. That's real atomicity, guaranteed by the DB engine (ACID). If something fails, the database undoes the changes for you — you don't write any "undo" code.

**Saga:** here `DebitCommand` goes to `account-service` (its own DB) and `CreditCommand` goes to `ledger-service` (a DIFFERENT DB, in a DIFFERENT process). There's no `@Transactional` that can wrap both calls, because **there's no shared database transaction across two microservices** — each one has its own `TransactionManager`, and there's no way to run a `ROLLBACK` that reaches both at once.

That's why, when step 3 (`CreditTargetAccount`) fails, the debit from step 1 **has already actually been committed** in `account-service`'s DB — there's no automatic way back. Saga solves this by sending a NEW, explicit command (`RefundCommand`) that manually undoes what was already saved. That's a "compensation", not a rollback.

**The table that sums up the difference:**

| | `@Transactional` | Saga |
|---|---|---|
| **Scope** | One DB, one process | Several DBs, several services |
| **Atomicity** | Real (ACID, guaranteed by the DB) | Not real — it's **eventual consistency** |
| **How it undoes a failure** | Automatic `ROLLBACK` from the DB engine | Hand-written compensating commands (`RefundCommand`, `ReleaseReservedFunds`...) |
| **When the failure is noticed** | Before anything is committed | Afterward — the earlier steps have already really been saved |

**They're not mutually exclusive — they're used TOGETHER, at different levels:** inside `account-service`, the method that handles `DebitCommand` almost certainly HAS its own `@Transactional` — to guarantee that, WITHIN that single service, the balance UPDATE happens atomically. Saga doesn't replace `@Transactional`; it operates one level above, coordinating several independent, local `@Transactional` blocks when the flow crosses microservice boundaries.

**Line for the interviewer:**
> *"`@Transactional` gives me real atomicity, but only within a single database. As soon as the business flow crosses microservices — each with its own DB — there's no real distributed transaction that can roll back automatically anymore. That's where I use Saga: each step really commits in its own service (usually with its own local `@Transactional`), and if a later step fails, I don't undo it with a rollback but with an explicit compensation that reverses the effect of the earlier step."*

---

## Where does `TransferSaga` actually live? — the orchestrator is a microservice too (Question 5 follow-up)

`TransferSaga` **doesn't live inside `account-service` or `ledger-service`**. It's its own component, usually deployed as an independent microservice (something like `transfer-orchestrator-service` or `saga-service`). It has no business logic of its own (it doesn't know how to calculate interest, or validate IBANs) — its only responsibility is to **coordinate the sequence of steps** by sending commands and reacting to events from the others.

So in the transfer Saga example there are actually **3 microservices** involved:

```
┌──────────────────────────┐
│  transfer-orchestrator    │  ← TransferSaga lives HERE (its own service)
│  (Saga Manager)           │     No business DB, just the saga's own state
└──────────┬────────────────┘
           │ sends commands / listens to events (via Kafka or a CommandGateway)
     ┌─────┴─────┐
     ▼           ▼
┌──────────┐  ┌──────────┐
│ account- │  │ ledger-  │  ← each with its own DB and its own local @Transactional
│ service  │  │ service  │
└──────────┘  └──────────┘
```

**When you'd use this pattern (orchestration) instead of something else:**

1. **When the flow crosses 3 or more microservices** — with 2 services, you can often get by with *choreography* (each service listens to the previous one's event and reacts, with no central director). But as soon as you add a third one (here: orchestrator + account-service + ledger-service), choreography becomes hard to follow: nobody has a full view of "what step is transfer X on right now?". Orchestration centralizes that in one place.

2. **When you need traceability and auditing of the whole flow** — critical in banking. With an orchestrator, `TransferSaga` keeps the state of EACH transfer (`transferId`) and you can query what step it's on, whether it failed, and which compensation ran. With pure choreography, reconstructing that means tracing events across every service.

3. **When the order of the steps matters and can change** — if tomorrow you need to add a "fraud check" step BEFORE the credit, with orchestration you only touch `TransferSaga`. With choreography, you'd have to touch the event-reaction logic in several services at once.

4. **When you need centralized timeouts and retries** — "if `ledger-service` doesn't respond within 30 seconds, compensate automatically" is a rule the orchestrator can apply uniformly across the whole saga.

**When you WOULDN'T use it (and would prefer choreography instead):** simple 2-step flows where the coupling of "one service reacts directly to another's event" is acceptable, and you don't need an extra component to build, maintain and deploy — for example, `order-service` publishes `OrderCreated` and `inventory-service` simply reacts by reserving stock, with nobody needing to orchestrate anything.

**Line for the interviewer:**
> *"I'd choose orchestration when the flow involves three or more services, I need centralized visibility into the state of each distributed transaction, and the order of steps is likely to change. The orchestrator — `TransferSaga` in this case — is a microservice in its own right, separate from `account-service` and `ledger-service`, with no business logic of its own: it only coordinates commands and reacts to events. For two-step flows with low coupling, I'd use choreography instead."*