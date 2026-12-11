# DAST local de la demo

El escaneo usa OWASP ZAP Automation Framework fijado por digest (`zap-image.txt`),
con reglas activas y pasivas y `exitStatus.errorLevel: Medium`. Solo se admiten los
falsos positivos precisos y revisados que se describen abajo; no se aceptan vulnerabilidades reales. Un error de herramienta, un reporte ausente o una cobertura incompleta
hacen fallar `scripts/dast.sh`.

Requiere Docker, Python 3 con PyYAML y los ocho servicios locales. Desde `axiz-demo`,
levanta la demo con el perfil adicional `dast`. Detén primero los servicios ya iniciados:
`up` conserva los procesos existentes y no les cambia el perfil. `stop` conserva la
infraestructura y sus datos.

```bash
scripts/demo.sh stop
AXIZ_JAVA_OPTS='-Dspring.profiles.include=dast -XX:TieredStopAtLevel=1 -XX:MaxRAMPercentage=10' scripts/demo.sh up --build
scripts/dast.sh
python3 -m unittest discover -s scripts/test -p 'test_dast*.py' -v
```

El realm local incluye clientes `dast-<servicio>` y `dast-<servicio>-machine` con
vigencia de una hora. Son identidades de prueba, sin uso fuera de esta demo. Cada
servicio recibe tokens nuevos antes de su escaneo; el runner rechaza una vigencia
menor que su presupuesto. Payment-orders usa la identidad de máquina solo para
cambiar estados y la de usuario para crear órdenes. Nunca se imprime el token ni
se lo pasa como argumento del proceso.

El flujo de contraseña de esos clientes sirve exclusivamente para automatizar las identidades
de usuario del realm local desechable. Este realm y sus credenciales no deben promocionarse
a entornos compartidos o productivos; los consumidores definen allí su flujo de identidad.

El perfil `local & dast` eleva únicamente la cuota del cliente autenticado
`dast-payments-ux`. Conserva el limitador Redis y su política fail-closed; los otros
clientes mantienen su cuota. `scripts/scenarios.sh` verifica el límite normal.
La cuota compara la clave completa (emisor, cliente y grupo de rutas) y rechaza arrancar
si la regla de pagos se cambia de `client` a `subject`; no basta que coincida un sufijo.

Antes de cada escaneo se ejecuta una referencia funcional 2xx por operación y se
preparan identificadores reales. Esa referencia no cuenta como cobertura activa.
ZAP conserva los mensajes temporales con `scanner.persistTemporaryMessages=true` y
exporta HAR con `source: all`; las copias temporales y retenidas del mismo intercambio
se cuentan una sola vez únicamente si coinciden timestamp, duración, solicitud y respuesta completos; el HTTP Sender marca el run y el iniciador real
(`ACTIVE_SCANNER_INITIATOR`), exige `X-ZAP-Scan-ID` para excluir sondas de rutas y genera un UUID nuevo por petición mutante. El gate
coteja método, plantilla, base path y ventana temporal contra el contrato. Cada
operación debe recibir tráfico activo autenticado distinto de errores sistemáticos
401/403/404/405/429/5xx; 400 y 422 pueden ser rechazos correctos de ataques.
También falla ante cualquier 5xx aislado, aunque esa operación tenga otras respuestas válidas.

El sender restaura `Authorization` y `Idempotency-Key` para mantener la identidad y evitar
replays durante el ataque. Por ello, ZAP no acredita fuzzing de esas dos cabeceras.
Los escenarios funcionales de seguridad e idempotencia verifican tokens ausentes/inválidos,
claves ausentes y reuso con distinto cuerpo; ese alcance tampoco equivale a fuzzing exhaustivo.

Los resultados se crean en `target/dast/<run>/`, nunca se reutilizan. Comparte solo
los resúmenes JSON/HTML de ese directorio. Los subdirectorios `*.private` tienen
permiso 700 y contienen HAR, reportes nativos y logs que pueden incluir credenciales
y payloads: no deben subirse como artefactos públicos. Los resúmenes conservan los
hashes de los originales para vincular la evidencia sin divulgarla.

`DAST_MAX_MINUTES` acota cada escaneo (1–45, predeterminado 10). Durante cada pasada el runner
sondea el destino cada medio segundo: ZAP no registra las peticiones que no conectan, así que
un port-forward caído a mitad del escaneo dejaría reglas sin ejecutar y la pasada parecería
completa. Si alguna sonda es rechazada, la pasada se descarta y se repite una vez; si vuelve
a ocurrir, el servicio falla. El presupuesto del token cubre ese reintento. `DAST_TARGETS` permite
seleccionar servicios y puertos locales; las referencias de otros servicios usan
los puertos de la demo. El runner rechaza destinos remotos y tags de imagen sin digest.

Referencias oficiales: [Automation Framework](https://www.zaproxy.org/docs/desktop/addons/automation-framework/),
[exportación HAR](https://www.zaproxy.org/docs/desktop/addons/import-export/automation/),
[exitStatus](https://www.zaproxy.org/docs/desktop/addons/automation-framework/job-exitstatus/).

## Falsos positivos revisados el 28-11-2026

`scripts/dast_filters.py` contiene filtros nativos `alertFilter` con caducidad
27-01-2027. En los servicios con filtros, el runner hace primero un escaneo nativo completo
sin filtros y conserva su HAR, log y `alerts-original.json`. Verifica que toda
alerta bloqueante coincida con la revisión y que sus respuestas HTTP sean el JSON
de negocio esperado o la sonda sin detalles. Luego ejecuta otro escaneo completo
con los filtros nativos registrados antes de atacar; este segundo run debe pasar
el gate nativo y la cobertura por operación. El presupuesto del token cubre ambos. El gate no admite clasificaciones ajenas a estos
filtros. Una evidencia o ruta diferente permanece bloqueante.

| Regla | Alcance exacto | Evidencia y motivo |
|---|---|---|
| 40042 | payments-history, GET `/actuator/health`, sin parámetro ni ataque | Únicamente el JSON literal `{"groups":["liveness","readiness"],"status":"UP"}`. Es la sonda pública sin componentes, versiones, rutas ni secretos. Un cuerpo con detalles no coincide. |
| 6 | banking-core, POST `/v1/credits`, parámetro `holderId`, ataque literal `credits`, evidencia vacía | Heurística de baja confianza que compara respuestas al usar el nombre del endpoint como valor. `CoreCreditGateway.request` construye DOM de cuenta, importe, moneda y referencia; no usa holderId ni abre archivos. La respuesta observada es el JSON 201 del movimiento, sin contenido de archivo. |
| 6 | payment-process, POST `/v1/payment-processes`, parámetro `customerId`, ataque literal `payment-processes`, evidencia vacía | El identificador se copia a `PaymentInstruction` y al campo JSON `holderId` del débito; no se interpreta como ruta ni comando. La respuesta 201 identifica la saga; su aceptación no demuestra lectura de archivos. |

No se filtra la regla 6 para otros valores, parámetros, rutas, métodos o evidencias.
La alerta 30001 de beneficiarios se corrige validando el tamaño del identificador
antes de DynamoDB; no tiene excepción.

`scripts/test/zap_native_probe.py` valida el digest fijado de ZAP contra un servidor de prueba:
el gate nativo falla ante un Medium real, el filtro exacto de `/actuator/health` se aplica y una
respuesta de salud con detalles se rechaza. Requiere Docker y se ejecuta al cambiar
`zap-image.txt`; un argumento opcional limita la ejecución a uno de sus casos (`clean`,
`medium-with-unrelated-filter`, `health-original-rejected`, `health-filter` o
`health-details-rejected`).

```bash
python3 scripts/test/zap_native_probe.py
```

[Contrato oficial de filtros](https://www.zaproxy.org/docs/desktop/addons/alert-filters/automation/).

La plantilla nativa `traditional-json` del digest fijado omite las instancias de
alertas con confianza `False Positive`, aunque se soliciten todas las confianzas.
Por ello, los detalles y el conteo de estas instancias se toman del escaneo nativo
sin filtros conservado en `original/`; nunca se reconstruyen a partir de una
severidad omitida. El reporte final conserva regla, riesgo original, confianza y
hash del original. La prueba nativa de la misma ruta con componentes de salud
confirma que el filtro no la oculta.
