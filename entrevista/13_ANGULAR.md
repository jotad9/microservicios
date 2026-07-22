````markdown
# 🅰️ Angular — Guía de supervivencia para la entrevista

> [← Volver al índice](./README.md)
>
> Eres backend, pero en banca corporativa a menudo hay fullstack o colaboración con el equipo frontend. Aquí tienes lo que un entrevistador técnico te puede preguntar sobre Angular.

---

## 🔑 El concepto más importante antes de empezar

Angular es un **framework SPA (Single Page Application)**. Significa que el navegador descarga UNA sola página HTML y Angular va cambiando lo que muestra sin recargar. El servidor (tu Spring Boot) solo proporciona datos via REST/JSON.

```
ANTES (aplicaciones tradicionales):
  Navegador → GET /pagos → Servidor devuelve HTML completo → recarga la página

CON ANGULAR (SPA):
  Navegador → carga Angular una sola vez
  Angular   → GET /api/pagos → Spring Boot devuelve JSON
  Angular   → actualiza SOLO la parte de la pantalla que cambia → sin recarga
```

---

## 🏗️ Estructura de un proyecto Angular

```
src/
├── app/
│   ├── app.component.ts          ← componente raíz (el "main")
│   ├── app.routes.ts             ← rutas de la aplicación (Angular 17+)
│   ├── features/
│   │   ├── payments/
│   │   │   ├── payment-list/
│   │   │   │   ├── payment-list.component.ts
│   │   │   │   ├── payment-list.component.html
│   │   │   │   └── payment-list.component.css
│   │   │   └── payment-detail/
│   │   └── accounts/
│   ├── shared/
│   │   ├── services/
│   │   │   └── payment.service.ts    ← llama a tu Spring Boot
│   │   └── models/
│   │       └── payment.model.ts      ← interfaces TypeScript
│   └── core/
│       └── interceptors/
│           └── auth.interceptor.ts   ← añade el JWT a cada petición
├── environments/
│   ├── environment.ts             ← dev: apunta a localhost:8080
│   └── environment.prod.ts        ← prod: apunta a tu API real
└── main.ts
```

---

## 🧱 Los 4 bloques fundamentales de Angular

### 1. Componente — la pieza básica de UI

Un componente = una parte de la pantalla (una tabla, un formulario, un botón).

```typescript
// payment-list.component.ts
@Component({
  selector: 'app-payment-list',       // ← el tag HTML que usas: <app-payment-list>
  standalone: true,                   // Angular 17+: sin NgModule
  imports: [CommonModule, RouterLink],
  templateUrl: './payment-list.component.html',
  styleUrl: './payment-list.component.css'
})
export class PaymentListComponent implements OnInit {

  payments: Payment[] = [];           // datos que se muestran en el HTML
  isLoading = false;

  constructor(private paymentService: PaymentService) {}  // inyección de dependencias

  ngOnInit(): void {                  // como @PostConstruct en Spring
    this.loadPayments();
  }

  loadPayments(): void {
    this.isLoading = true;
    this.paymentService.getPayments()
      .subscribe({
        next: (data) => {
          this.payments = data;
          this.isLoading = false;
        },
        error: (err) => console.error('Error cargando pagos', err)
      });
  }
}
```

```html
<!-- payment-list.component.html -->
<div *ngIf="isLoading">Cargando...</div>

<table *ngIf="!isLoading">
  <tr *ngFor="let payment of payments">   <!-- bucle, como th:each en Thymeleaf -->
    <td>{{ payment.id }}</td>
    <td>{{ payment.amount | currency:'EUR' }}</td>
    <td>{{ payment.status }}</td>
  </tr>
</table>
```

---

### 2. Servicio — quien llama a tu Spring Boot

```typescript
// payment.service.ts
@Injectable({
  providedIn: 'root'     // singleton en toda la app (como @Service en Spring)
})
export class PaymentService {

  private apiUrl = 'http://localhost:8080/v1/payments';

  constructor(private http: HttpClient) {}  // HttpClient = el "RestTemplate" de Angular

  getPayments(): Observable<Payment[]> {
    return this.http.get<Payment[]>(this.apiUrl);
  }

  getPaymentById(id: string): Observable<Payment> {
    return this.http.get<Payment>(`${this.apiUrl}/${id}`);
  }

  createPayment(payment: CreatePaymentRequest): Observable<Payment> {
    return this.http.post<Payment>(this.apiUrl, payment);
  }

  updatePaymentStatus(id: string, status: string): Observable<Payment> {
    return this.http.patch<Payment>(`${this.apiUrl}/${id}`, { status });
  }
}
```

---

### 3. Modelo — la interfaz TypeScript (como tu DTO en Java)

```typescript
// payment.model.ts
export interface Payment {
  id: string;
  amount: number;
  currency: string;
  status: 'PENDING' | 'SETTLED' | 'FAILED';  // como un enum
  createdAt: string;
  debtor: {
    iban: string;
    name: string;
  };
}

export interface CreatePaymentRequest {
  amount: number;
  currency: string;
  debtorIban: string;
  creditorIban: string;
  idempotencyKey: string;   // ← la key de idempotencia que genera el frontend
}
```

---

### 4. Interceptor — añade el JWT a todas las peticiones automáticamente

```typescript
// auth.interceptor.ts — equivalente a un Filter en Spring Boot
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const token = localStorage.getItem('access_token');

  if (token) {
    // Clona la request y añade el header Authorization
    const authReq = req.clone({
      headers: req.headers.set('Authorization', `Bearer ${token}`)
    });
    return next(authReq);   // continúa con la request modificada
  }

  return next(req);         // sin token, continúa sin modificar
};

// En app.config.ts:
provideHttpClient(withInterceptors([authInterceptor]))
```

---

## 🆕 Novedades de Angular 17-21 que debes conocer

### Signals — la novedad más importante

Antes de Angular 16 usabas `RxJS Observable` para todo. Los **Signals** son una forma más simple de manejar el estado reactivo.

```typescript
// ❌ Antes (con Subject/BehaviorSubject de RxJS — más complejo)
export class PaymentComponent {
  private paymentsSubject = new BehaviorSubject<Payment[]>([]);
  payments$ = this.paymentsSubject.asObservable();
}

// ✅ Ahora con Signals (Angular 16+) — más simple y legible
export class PaymentComponent {
  payments = signal<Payment[]>([]);        // ← como una variable reactiva
  isLoading = signal(false);
  total = computed(() => this.payments().length);   // ← se recalcula automáticamente

  loadPayments() {
    this.isLoading.set(true);
    this.paymentService.getPayments().subscribe(data => {
      this.payments.set(data);             // ← actualizar el signal
      this.isLoading.set(false);
    });
  }
}
```

```html
<!-- En el HTML accedes al signal como una función -->
<div *ngIf="isLoading()">Cargando...</div>
<p>Total pagos: {{ total() }}</p>
```

---

### Nueva sintaxis de plantillas (Angular 17+)

```html
<!-- ❌ Antes: directivas de atributo -->
<div *ngIf="isLoading">Cargando...</div>
<tr *ngFor="let p of payments">...</tr>

<!-- ✅ Ahora: bloque @if / @for (como Kotlin/Swift) -->
@if (isLoading()) {
  <div>Cargando...</div>
} @else {
  <table>
    @for (payment of payments(); track payment.id) {
      <tr>
        <td>{{ payment.amount | currency:'EUR' }}</td>
        <td>{{ payment.status }}</td>
      </tr>
    }
  </table>
}
```

---

### Standalone Components (Angular 14+, por defecto en 17+)

Antes todos los componentes pertenecían a un `NgModule`. Ahora son independientes:

```typescript
// ✅ Angular 17+ — sin NgModule, cada componente declara sus dependencias
@Component({
  standalone: true,
  imports: [
    CommonModule,
    ReactiveFormsModule,    // solo importas lo que necesitas
    RouterLink
  ],
  ...
})
export class PaymentFormComponent { }
```

---

### Defer loading — carga diferida de componentes pesados

```html
<!-- El componente pesado solo se carga cuando el usuario lo necesita -->
@defer (on viewport) {
  <app-heavy-chart [data]="analyticsData()" />
} @placeholder {
  <div>Cargando gráfica...</div>
}
```

---

## 🔄 Ciclo de vida de un componente

```typescript
@Component({...})
export class PaymentDetailComponent
  implements OnInit, OnChanges, OnDestroy {

  @Input() paymentId!: string;      // ← recibe datos del componente padre

  ngOnChanges(changes: SimpleChanges) {
    // Se ejecuta cuando cambia un @Input
    // Como cuando el usuario navega de /payments/123 a /payments/456
  }

  ngOnInit() {
    // Se ejecuta UNA VEZ al crear el componente (como @PostConstruct)
    this.loadPayment(this.paymentId);
  }

  ngOnDestroy() {
    // Se ejecuta al destruir el componente
    // MUY IMPORTANTE: cancelar subscriptions activas para evitar memory leaks
    this.subscription.unsubscribe();
  }
}
```

---

## 📡 Observables vs Promises vs Signals

```
Promise:   para operaciones que ocurren UNA VEZ (como async/await en Java)
           fetch('/api/pagos').then(data => ...)

Observable: para streams de datos que pueden emitir MÚLTIPLES valores
            WebSocket, polling, formularios reactivos
            → httpClient.get() devuelve Observable

Signal:     para estado local del componente (Angular 16+)
            → La forma más simple de reactividad
```

---

## 📝 Formularios reactivos — para formularios complejos en banca

```typescript
// Formulario de transferencia con validación
export class TransferFormComponent {

  transferForm = this.fb.group({
    debtorIban:   ['', [Validators.required, Validators.pattern(/^ES\d{22}$/)]],
    creditorIban: ['', [Validators.required, Validators.pattern(/^[A-Z]{2}\d{2}.{1,30}$/)]],
    amount:       [null, [Validators.required, Validators.min(0.01), Validators.max(999999)]],
    currency:     ['EUR', Validators.required],
    concept:      ['', Validators.maxLength(140)]
  });

  constructor(private fb: FormBuilder, private paymentService: PaymentService) {}

  onSubmit() {
    if (this.transferForm.invalid) return;    // no enviar si hay errores

    const idempotencyKey = crypto.randomUUID();   // ← la key de idempotencia

    this.paymentService.createPayment({
      ...this.transferForm.value,
      idempotencyKey                             // ← se envía al backend
    }).subscribe({
      next: () => alert('Transferencia enviada'),
      error: (err) => alert(`Error: ${err.message}`)
    });
  }

  // Acceso fácil a los errores de validación en el HTML
  get amount() { return this.transferForm.get('amount'); }
}
```

```html
<form [formGroup]="transferForm" (ngSubmit)="onSubmit()">
  <input formControlName="amount" type="number" />

  @if (amount?.invalid && amount?.touched) {
    <span class="error">Importe requerido (0.01 - 999.999)</span>
  }

  <button type="submit" [disabled]="transferForm.invalid">Enviar</button>
</form>
```

---

## 🛣️ Routing — navegación entre páginas

```typescript
// app.routes.ts
export const routes: Routes = [
  { path: '',           redirectTo: '/dashboard', pathMatch: 'full' },
  { path: 'dashboard',  component: DashboardComponent },
  { path: 'payments',   component: PaymentListComponent },
  { path: 'payments/:id', component: PaymentDetailComponent },

  // Lazy loading — el módulo de admin solo se descarga si el usuario va a /admin
  {
    path: 'admin',
    loadChildren: () => import('./features/admin/admin.routes')
      .then(m => m.adminRoutes),
    canActivate: [authGuard]   // ← protege la ruta con un guard
  },

  { path: '**', component: NotFoundComponent }  // ruta 404
];
```

---

## 🔐 Guard — proteger rutas (como Spring Security pero en el frontend)

```typescript
// auth.guard.ts
export const authGuard: CanActivateFn = (route, state) => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (authService.isLoggedIn()) {
    return true;                          // ✅ tiene token → puede pasar
  }

  router.navigate(['/login']);            // ❌ sin token → redirige al login
  return false;
};

// Importante para la entrevista:
// El guard SOLO protege la navegación en el navegador.
// La seguridad real está en tu Spring Boot (el JWT se valida en el backend).
// Un usuario puede saltarse el guard con las DevTools. El backend NO.
```

---

## ❓ Preguntas típicas de Angular en entrevista + respuestas

---

**"¿Qué diferencia hay entre un componente y un servicio?"**

```
Componente: gestiona una parte de la interfaz visual (HTML + lógica de presentación)
            tiene ciclo de vida (ngOnInit, ngOnDestroy)
            se destruye cuando el usuario navega a otra pantalla

Servicio:   lógica de negocio y comunicación con el backend
            singleton en toda la app (se comparte entre componentes)
            persiste durante toda la sesión del usuario
            NO tiene HTML ni lógica de presentación
```

---

**"¿Qué es la inyección de dependencias en Angular?"**

```typescript
// Igual que Spring Boot, pero en el frontend

// Spring Boot:
@Service
public class PaymentService { }
@Autowired
private PaymentService paymentService;

// Angular:
@Injectable({ providedIn: 'root' })    // ← equivalente a @Service
export class PaymentService { }

constructor(private paymentService: PaymentService) { }  // ← equivalente a @Autowired
// Angular crea UNA SOLA instancia y la inyecta donde se necesite
```

---

**"¿Qué es un Observable y para qué lo usas?"**

```
Un Observable es como un stream de datos que puede emitir valores con el tiempo.
HttpClient.get() devuelve un Observable porque la respuesta HTTP tarda en llegar.

Es similar al CompletableFuture de Java pero más potente:
  → puede emitir múltiples valores (WebSocket, polling)
  → se puede transformar (map, filter, combineLatest)
  → se puede cancelar (unsubscribe)

Importante: un Observable NO hace nada hasta que alguien se suscribe.
  this.http.get('/api/pagos')           ← no hace la petición todavía
  this.http.get('/api/pagos').subscribe() ← AHORA sí hace la petición HTTP
```

---

**"¿Qué es el Change Detection en Angular?"**

```
Angular comprueba si el estado del componente ha cambiado para actualizar el HTML.
Por defecto lo comprueba CONSTANTEMENTE (cada evento, cada setTimeout...).

Optimización — ChangeDetectionStrategy.OnPush:
  Solo actualiza el componente cuando:
  - Cambia un @Input (referencia nueva)
  - Se dispara un evento desde el componente
  - Se usa async pipe o Signals

@Component({
  changeDetection: ChangeDetectionStrategy.OnPush  // ← mejor rendimiento
})

Con Signals (Angular 16+): Angular sabe exactamente QUÉ cambió
y solo actualiza esa parte del DOM → el futuro de Angular.
```

---

**"¿Cómo evitas memory leaks en Angular?"**

```typescript
// PROBLEMA: si no cancelas la subscription, sigue viva aunque el componente muera
export class PaymentComponent implements OnInit, OnDestroy {
  private sub!: Subscription;

  ngOnInit() {
    this.sub = this.paymentService.getPayments()
      .subscribe(data => this.payments = data);
  }

  ngOnDestroy() {
    this.sub.unsubscribe();    // ← SIEMPRE cancelar en ngOnDestroy
  }
}

// ✅ Forma moderna — async pipe (cancela sola automáticamente):
// En el TypeScript:
payments$ = this.paymentService.getPayments();

// En el HTML (Angular cancela la subscription automáticamente al destruir el componente):
<tr *ngFor="let p of payments$ | async">
```

---

**"¿Qué diferencia hay entre `ngIf` y `hidden`?"**

```html
<!-- hidden: el elemento EXISTE en el DOM pero está invisible (display:none) -->
<div [hidden]="!isLoading">Cargando...</div>

<!-- ngIf / @if: el elemento NO EXISTE en el DOM cuando la condición es false -->
@if (isLoading) { <div>Cargando...</div> }

Cuándo usar cada uno:
  hidden → si el elemento aparece y desaparece frecuentemente (evita recrearlo)
  @if   → si es un componente pesado que no quieres ni inicializar hasta que se necesite
```

---

**"¿Cómo harías que un formulario de transferencia no se envíe dos veces?"**

```typescript
// Exactamente el mismo problema que el doble clic en el backend, pero en el frontend:

isSubmitting = signal(false);

onSubmit() {
  if (this.isSubmitting()) return;   // ← guard de doble envío
  this.isSubmitting.set(true);

  const idempotencyKey = crypto.randomUUID();   // ← genera la key ANTES de enviar

  this.paymentService.createPayment({ ...this.form.value, idempotencyKey })
    .subscribe({
      next: ()  => { this.isSubmitting.set(false); },
      error: () => { this.isSubmitting.set(false); }  // reactivar si falla
    });
}
```

```html
<!-- Desactiva el botón mientras se envía -->
<button [disabled]="isSubmitting()" (click)="onSubmit()">
  {{ isSubmitting() ? 'Enviando...' : 'Transferir' }}
</button>
```

---

## 📌 Resumen para decirle al entrevistador

> *"Con Angular trabajo con la arquitectura de componentes standalone de Angular 17+, usando Signals para el estado reactivo local —que es más simple y eficiente que los Subject de RxJS— y HttpClient con interceptores para añadir automáticamente el JWT a todas las peticiones al backend. Para formularios complejos como los de transferencia bancaria uso formularios reactivos con validación integrada y genero la Idempotency Key en el frontend antes de enviar la petición, de manera que los reintentos o dobles clics usen siempre la misma key y el backend pueda detectar duplicados. Para seguridad de rutas uso Guards, aunque siempre teniendo claro que la seguridad real está en Spring Boot —el Guard solo mejora la experiencia de usuario."*
````

