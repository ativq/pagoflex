# PagoFlex - Aplicación Móvil (Android / Kotlin / Jetpack Compose)

Aplicación móvil desarrollada en **Kotlin** y **Jetpack Compose** para el proyecto **PagoFlex** (Evaluación Sumativa 3). Permite a los usuarios finales, ejecutivos de empresas y agentes de soporte gestionar, consultar y pagar compromisos financieros de forma centralizada, segura e intuitiva.

---

## Características Principales

### 1. Autenticación y Gestión de Usuarios
- **Inicio de sesión real**: Validación de credenciales conectada a base de datos local SQLite/Room (con 15 cuentas pre-sembradas con contraseña `admin123`).
- **Registro de usuarios**: Alta de nuevos usuarios finales con validaciones en ViewModel.
- **Recuperación de contraseña y Edición de Perfil**: Captura de foto de perfil con la **cámara nativa** del dispositivo y cambio de contraseña.

### 2. Gestión de Compromisos y Pagos
- **Listados paginados**: Visualización optimizada con límite de 5 elementos y botón "Mostrar más".
- **Flujo de pago con Funciones Nativas**: Notificaciones push de vencimiento, vibración háptica al completar pagos y compartir comprobantes mediante `Intent.ACTION_SEND`.
- **Formato automático de RUT**: Conversión inteligente al digitar.

### 3. Roles del Sistema
- **Usuario Final**: Consulta de compromisos, pagos, historial, reportes y recomendaciones.
- **Ejecutivo de Empresa**: Portal de cobranza, tasa de recaudación y registro de nuevas cuotas.
- **Agente PagoFlex**: Reportes consolidados y análisis de cumplimiento.

---

## Tecnologías y Arquitectura
- **Lenguaje**: Kotlin (100%).
- **UI Toolkit**: Jetpack Compose & Material 3 (Paleta Emerald Teal & Coral).
- **Arquitectura**: MVVM con StateFlow.
- **Persistencia**: Room / SQLite con seed data de Anexo 9.
- **Pruebas Unitarias**: 14 pruebas unitarias en `app/src/test` (pasando 100%).

---

## Pruebas Unitarias
Para ejecutar las pruebas unitarias:
```bash
./gradlew test
```

CUENTAS

CLAVE DE TODAS LAS CUENTAS: admin123

5 Usuarios Finales:

crojas@correo.ejemplo (RUT: 15.834.207-3) — Camila Rojas
lmunoz@correo.ejemplo (RUT: 12.476.318-5) — Luis Muñoz
rcontreras@correo.ejemplo (RUT: 6.893.541-5) — Rosa Contreras
msoto@correo.ejemplo (RUT: 21.045.873-5) — Matías Soto
fgodoy@correo.ejemplo (RUT: 17.562.904-1) — Fernanda Godoy

5 Agentes PagoFlex:

alagos@pagoflex.ejemplo (RUT: 16.248.317-K) — Andrés Lagos
dortiz@pagoflex.ejemplo (RUT: 18.352.091-1) — Daniela Ortiz
rsalinas@pagoflex.ejemplo (RUT: 13.907.264-2) — Ricardo Salinas
vparedes@pagoflex.ejemplo (RUT: 17.781.435-0) — Valentina Paredes
tvidal@pagoflex.ejemplo (RUT: 19.564.028-9) — Tomás Vidal

5 Ejecutivos de Empresas:

psaavedra@altosmaipo.ejemplo (RUT: 14.629.853-2) — Paula Saavedra (Altos del Maipo)
mfuentes@bosquenativo.ejemplo (RUT: 11.853.720-3) — Marco Fuentes (Colegio Bosque Nativo)
chenriquez@creditoandino.ejemplo (RUT: 15.370.946-7) — Claudia Henríquez (Crédito Andino)
fmorales@creditoandino.ejemplo (RUT: 17.095.482-3) — Felipe Morales (Crédito Andino)
mleiva@plazaoriente.ejemplo (RUT: 12.584.396-4) — Mónica Leiva (Arriendos Plaza Oriente)
