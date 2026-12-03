# Bank Group — Sistema multiagente para la predicción de depósitos bancarios

Proyecto de **Programación Avanzada (curso 2026/2027)**. Bank Group desarrolla un sistema multiagente en Java que utiliza **JADE** para coordinar agentes autónomos y **Smile** para entrenar modelos de aprendizaje automático. El objetivo es estimar si un cliente contratará un depósito bancario a partir de sus características y de su historial, antes de comenzar una nueva campaña.

## Autores

| Integrante | Parte |
|---|---|
| Diego Baños García | A — Agente de datos y preprocesamiento |
| Iván Calvo Benito | B — Aprendiz de regresión logística |
| Pablo Jonás Romo González | C — Aprendiz Random Forest |
| Marcos Paradinas-Brockmann del Arco | D — Agente coordinador |
| Paula Martínez Rivera | E — Agente evaluador |
| Guilherme Manuel Días Da Fonseca | F — Agente interfaz e integración |

> Proyecto desarrollado en grupo para la asignatura de Programación Avanzada (Universidad de Salamanca). Este repositorio contiene la versión final entregada; la memoria completa está en [`docs/memoria.pdf`](docs/memoria.pdf). Mi aportación (Iván Calvo Benito) es la parte B: el aprendiz de regresión logística (`LogisticLearner`, `LogisticCrossValidation` y `LogisticLearnerTest`).

## 1. Objetivos y alcance

El sistema distribuye el trabajo entre seis agentes especializados:

- preparar y proporcionar los datos de forma común;
- entrenar y ejecutar distintos modelos de clasificación;
- comparar los modelos mediante validación cruzada;
- coordinar las tareas y seleccionar el modelo;
- evaluar las predicciones de forma independiente;
- permitir que un usuario solicite una predicción.

La aplicación tiene finalidad académica. Sus resultados describen el conjunto de datos utilizado y no deben interpretarse como una garantía de contratación ni como una estimación de la tasa real de contratación de una entidad bancaria.

## 2. Arquitectura multiagente

La solución está formada por seis agentes JADE:

| Agente | Responsabilidad |
|---|---|
| **DataAgent (A)** | Carga el conjunto de datos, valida su estructura, realiza el preprocesamiento y proporciona los lotes de entrenamiento, validación, prueba y transformación de nuevos clientes. |
| **Logistic Learner (B)** | Entrena el modelo de regresión logística, realiza predicciones y proporciona sus resultados al coordinador y al evaluador. |
| **Forest Learner (C)** | Entrena el modelo Random Forest y realiza predicciones utilizando la vista de datos correspondiente. |
| **CoordinatorAgent (D)** | Coordina el entrenamiento y la predicción, obtiene los resultados de validación cruzada, selecciona el modelo y dirige las solicitudes. |
| **EvaluatorAgent (E)** | Recibe predicciones y obtiene las etiquetas reales de forma separada. Calcula las métricas y asocia los resultados mediante el identificador del conjunto de datos, la partición y el identificador de fila. |
| **InterfaceAgent (F)** | Interactúa con el usuario, recoge los datos de un cliente, envía la solicitud al coordinador y presenta la probabilidad y la conclusión. |

Los agentes se comunican mediante mensajes ACL de JADE. La interacción sigue los patrones FIPA-Request, con performativas como `REQUEST`, `AGREE`, `INFORM`, `REFUSE` y `FAILURE`, según el resultado de cada operación.

### Flujo de una predicción

1. El usuario introduce los datos desde la interfaz o selecciona el cliente de ejemplo.
2. `InterfaceAgent` envía una petición al `CoordinatorAgent`.
3. El coordinador determina qué aprendiz debe atender la solicitud.
4. El aprendiz solicita al `DataAgent` la transformación del cliente con el preprocesador correspondiente.
5. El aprendiz calcula la probabilidad de contratación.
6. El resultado vuelve al coordinador y después a la interfaz.
7. La interfaz muestra el modelo utilizado, la probabilidad estimada y la conclusión.

El `EvaluatorAgent` participa en la evaluación experimental de los modelos. No interviene en cada consulta ordinaria de predicción del usuario.

## 3. Conjunto de datos

Se utiliza una versión del conjunto **Bank Marketing**, procedente de campañas de comercialización de depósitos bancarios.

- **Archivo:** `data/raw/bank.xls`.
- **Contenido:** CSV separado por comas, aunque el archivo tenga extensión `.xls`.
- **Observaciones:** 11.162.
- **Columnas originales:** 17, incluido el objetivo.
- **Variable objetivo:** `deposit`, codificada como `no = 0` y `yes = 1`.

El escenario de predicción se sitúa **antes de iniciar la campaña actual**. Por este motivo, no se utilizan variables que solo se conocen durante o después de esa campaña: `duration`, `campaign`, `day`, `month` y `contact`.

### Variables de entrada

El sistema utiliza las siguientes once variables:

| Variable | Significado |
|---|---|
| `age` | Edad del cliente, en años. |
| `job` | Tipo de ocupación. |
| `marital` | Estado civil. |
| `education` | Nivel educativo. |
| `default` | Indica si el cliente tiene crédito en situación de impago. |
| `balance` | Saldo medio anual de la cuenta bancaria, en euros. Puede ser negativo. |
| `housing` | Indica si tiene un préstamo hipotecario. |
| `loan` | Indica si tiene un préstamo personal. |
| `pdays` | Días transcurridos desde el último contacto de una campaña anterior. El valor `-1` indica que no hubo contacto previo. |
| `previous` | Número de contactos realizados con el cliente antes de la campaña actual. |
| `poutcome` | Resultado de la campaña de marketing anterior. |

Los valores `unknown` se conservan cuando representan información desconocida. Si no hubo contactos anteriores (`previous = 0`), el sistema establece `pdays = -1` y `poutcome = unknown`.

### Preparación y transformación

El `DataAgent` centraliza el preprocesamiento para que ambos modelos trabajen con las mismas observaciones y con un esquema coherente:

- Las variables categóricas se codifican mediante one-hot encoding, con una categoría de referencia.
- Se contempla la aparición de categorías no observadas durante el entrenamiento mediante la categoría especial `__UNSEEN__`.
- Las variables binarias se codifican como 0/1.
- Para regresión logística se estandarizan las magnitudes numéricas utilizando parámetros calculados con los datos de entrenamiento.
- Random Forest recibe esas magnitudes sin estandarizar.
- No se aplica sobremuestreo artificial ni se eliminan automáticamente los valores extremos.
- El identificador de fila se conserva para relacionar predicciones y etiquetas, pero nunca se utiliza como predictor.

La versión actual genera 32 variables transformadas con el entrenamiento completo. El código utiliza los nombres y dimensiones proporcionados por el preprocesador, sin depender de un número de columnas fijado manualmente.

## 4. Partición y evaluación experimental

La partición es estratificada y reproducible. Se utiliza una semilla base 42 y cinco folds comunes para los dos modelos.

| Conjunto | Clase `no` | Clase `yes` | Total |
|---|---:|---:|---:|
| Entrenamiento | 4.698 | 4.231 | 8.929 |
| Prueba final | 1.175 | 1.058 | 2.233 |

La selección de modelos e hiperparámetros se realiza mediante validación cruzada. El conjunto de prueba permanece reservado para la evaluación final de la configuración seleccionada. En cada fold, las transformaciones se ajustan exclusivamente con sus datos de entrenamiento para evitar filtraciones de información.

El evaluador recibe las predicciones y solicita por separado las etiquetas reales. Las correspondencias se realizan mediante `datasetId`, partición e identificador de fila. De esta forma, los aprendices no utilizan las etiquetas del conjunto de prueba para entrenar ni para seleccionar el modelo.

## 5. Modelos de aprendizaje automático

Se comparan dos clasificadores binarios implementados con Smile 4.4.2.

### Regresión logística

La regresión logística utiliza la vista `LOGISTIC`, que contiene las variables categóricas codificadas y las magnitudes numéricas estandarizadas.

La configuración seleccionada mediante validación cruzada es:

- regularización (`lambda`): 100;
- tolerancia: `1e-5`;
- máximo de iteraciones: 500.

La probabilidad devuelta corresponde a la clase positiva, `yes = 1`.

### Random Forest

Random Forest utiliza la vista `FOREST`, con las mismas observaciones y variables, pero sin estandarizar las magnitudes numéricas.

La configuración final es:

- 300 árboles;
- profundidad máxima: 8;
- tamaño mínimo de hoja: 5;
- número de variables consideradas por división: aproximadamente la raíz cuadrada del número de predictores;
- criterio Gini y muestreo bootstrap;
- semillas derivadas de 42 para favorecer la reproducibilidad.

### Comparación y selección

Los resultados de validación cruzada obtenidos para la configuración final son:

| Modelo | ROC-AUC media en validación cruzada |
|---|---:|
| Regresión logística | 0,7063 |
| Random Forest | **0,7183** |

El coordinador selecciona **Random Forest** por presentar la mayor ROC-AUC media en validación cruzada.

En la evaluación final sobre el conjunto de prueba, Random Forest obtuvo una ROC-AUC de **0,7158** y una accuracy de **66,41 %**. Como referencia, predecir siempre la clase mayoritaria del conjunto original alcanzaría un 52,62 % de accuracy. La mejora debe interpretarse con prudencia: la capacidad predictiva de las variables disponibles antes de la campaña es moderada.

## 6. Comunicación entre agentes

La comunicación utiliza mensajes ACL y protocolos FIPA-Request. Los contenidos se intercambian mediante los objetos definidos en los protocolos del proyecto.

Entre las operaciones del servicio de datos se encuentran:

| Operación | Finalidad |
|---|---|
| `TRAIN` | Obtener los datos de entrenamiento y sus etiquetas para entrenar un modelo. |
| `TEST` | Obtener las observaciones de prueba sin sus etiquetas. |
| `CV_TRAIN` | Obtener los datos de entrenamiento de un fold. |
| `CV_VALID` | Obtener las observaciones de validación de un fold sin etiquetas. |
| `CV_VALID_LABELS` | Proporcionar al evaluador las etiquetas de validación. |
| `TEST_LABELS` | Proporcionar al evaluador las etiquetas del conjunto de prueba. |
| `TRANSFORM` | Transformar los datos de un nuevo cliente para el modelo seleccionado. |

El servicio de datos se anuncia en el Directory Facilitator (DF) con el tipo `bank-data-v1`. Los aprendices se registran con el tipo `bank-learner-v1`. La interfaz localiza al coordinador mediante el DF.

La respuesta `AGREE` indica que una petición ha sido aceptada, pero no significa que los datos o el resultado ya se hayan entregado. La respuesta con el contenido solicitado llega posteriormente mediante `INFORM`.

## 7. Instalación y requisitos

Requisitos del entorno:

- JDK 21.
- Maven 3.9 o posterior.
- JADE 4.3.
- Smile 4.4.2.
- Eclipse u otro IDE compatible con proyectos Maven (opcional).

Las versiones de las dependencias están definidas en `pom.xml`. No deben modificarse.

### Obtener y preparar el proyecto

Clonar el repositorio:

```bash
git clone https://github.com/IvanCalvoBenito/bank-group-sma.git
cd bank-group-sma
```

Abrir el proyecto en Eclipse:

1. Seleccionar `File → Import → Maven → Existing Maven Projects`.
2. Elegir la carpeta que contiene `pom.xml`.
3. Configurar JDK 21.
4. Esperar a que Maven descargue las dependencias.
5. Ejecutar `Maven → Update Project` si fuera necesario.

Comprobar la compilación y las pruebas:

```bash
mvn clean verify
```

La ejecución debe finalizar con `BUILD SUCCESS`.

El archivo original `data/raw/bank.xls` está incluido en el repositorio. No debe abrirse y volver a guardarse con Excel, ya que se debe conservar su contenido original y su huella SHA-256. La regla correspondiente de `.gitattributes` evita que Git modifique sus saltos de línea.

## 8. Ejecución de la aplicación

La aplicación completa se inicia desde la clase:

```text
app.Main
```

En Eclipse, ejecutar `Main.java` como **Java Application**, utilizando la raíz del proyecto como directorio de trabajo. La clase inicia el contenedor principal de JADE, configura los registros y arranca los agentes necesarios: datos, aprendices, evaluador, coordinador e interfaz.

También puede ejecutarse desde el entorno de desarrollo utilizando la configuración de ejecución preparada para el proyecto. Es importante que el directorio de trabajo sea la raíz, ya que el sistema utiliza rutas relativas como `data/raw/bank.xls` y `logs/sma.log`.

Al iniciarse, JADE muestra su interfaz gráfica. Los mensajes de los agentes se escriben en el archivo de registro configurado, mientras que la consola se reserva para la interacción con el usuario.

### Uso de la interfaz

El menú ofrece las siguientes opciones:

```text
=== Predicción de depósito ===
0) Salir
1) Introducir cliente
2) Cliente de ejemplo
```
- **0 — Salir:** cierra la aplicación.
- **1 — Introducir cliente:** permite introducir los once campos de entrada. Los campos categóricos muestran las opciones admitidas y permiten seleccionar una opción por número o por nombre. Los campos obligatorios no pueden dejarse vacíos.
- **2 — Cliente de ejemplo:** utiliza un conjunto de datos predefinido para comprobar rápidamente el funcionamiento.

En los campos numéricos, `balance` admite valores positivos, negativos y cero. `previous` representa el número de contactos anteriores con el cliente: si se deja en blanco se utiliza 0. Cuando `previous` es 0, no se solicitan `pdays` ni `poutcome`, porque se asignan automáticamente los valores correspondientes a la ausencia de contactos previos.

Al terminar la solicitud, la interfaz muestra el modelo utilizado, la probabilidad estimada de contratación y la conclusión obtenida a partir del umbral de decisión configurado.

## 9. Pruebas y herramientas de diagnóstico

Las pruebas automatizadas se encuentran en `src/test/java` y se ejecutan con:

```bash
mvn clean verify
```

También puede utilizarse la herramienta **Sniffer de JADE** para observar el intercambio de mensajes ACL entre los agentes. Para capturar los mensajes de inicialización, el Sniffer debe estar iniciado y los agentes seleccionados antes de que comience el intercambio que se desea analizar.

Los registros de ejecución se guardan en `logs/sma.log`, lo que permite consultar mensajes y errores sin mezclar toda la salida de JADE con el menú de la consola.

## 10. Estructura general del proyecto

```text
bank-group-sma/
├── data/
│   └── raw/
│       └── bank.xls
├── logs/
├── src/
│   ├── main/
│   │   └── java/
│   │       ├── app/
│   │       └── es/
│   │           └── bankgroup/
│   │               ├── agents/
│   │               ├── data/
│   │               ├── evaluation/
│   │               ├── integration/
│   │               ├── learning/
│   │               └── protocol/
│   └── test/
│       └── java/
├── .gitattributes
├── .gitignore
├── pom.xml
└── README.md
```

- `app`: punto de entrada y utilidades de consola.
- `agents`: agentes JADE y comportamientos asociados.
- `data`: lectura, validación, partición y preprocesamiento.
- `evaluation`: métricas y agente evaluador.
- `integration`: adaptadores entre las estructuras de datos y Smile.
- `learning`: interfaz común de aprendizaje, regresión logística y Random Forest.
- `protocol`: contratos y objetos de comunicación entre agentes.
- `src/test/java`: pruebas automatizadas.

Los datos derivados, los archivos compilados de `target/` y la configuración específica del IDE no forman parte del código fuente que se debe versionar.

## 11. Limitaciones

- El conjunto de datos no incluye un identificador real de cliente; por tanto, no se puede garantizar una separación estricta por persona entre entrenamiento y prueba.
- No se dispone de información temporal suficiente para realizar una evaluación temporal fiable.
- La distribución de clases del conjunto utilizado no demuestra cuál es la prevalencia real de contratación en una población bancaria.
- Las predicciones dependen de las variables disponibles antes de la campaña y no incorporan información de la campaña actual.
- El sistema tiene finalidad académica y no debe utilizarse como herramienta autónoma para tomar decisiones financieras reales.

## 12. Referencias

- Dataset Bank Marketing utilizado: https://www.kaggle.com/datasets/janiobachmann/bank-marketing-dataset
- Documentación del conjunto original UCI: https://archive.ics.uci.edu/dataset/222/bank+marketing
- JADE y protocolo FIPA-Request: https://jade.tilab.com/doc/api/jade/proto/AchieveREResponder.html
- Smile 4.4.2: https://github.com/haifengl/smile/tree/v4.4.2
- Repositorio del proyecto: https://github.com/IvanCalvoBenito/bank-group-sma

---

**Bank Group — Programación Avanzada, curso 2026/2027.**
