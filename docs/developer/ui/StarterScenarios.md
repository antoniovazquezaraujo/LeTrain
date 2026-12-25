# Prueba de primera partida en 2D y 3D

Medir si una persona nueva consigue mover y detener una locomotora en cinco minutos.

## Recorrido de referencia

1. Desde la portada, pulsar una tecla y confirmar **Learn to play** (Alt+P).
   La locomotora A debe estar seleccionada, con el motor encendido y el modo Drive activo.
   La pista debe indicar que `d` activa Drive y que ↑ y ↓ permiten arrancar y frenar.
   En 3D, comprobar que ↑ no mueve el tren con la ayuda abierta, que Esc cierra solo la ayuda
   y que la siguiente pulsación de Esc abre el menú. Repetir con el botón Cerrar.
2. En partida, pulsar Esc y elegir **Scenarios** (Alt+C). Comprobar que Esc vuelve
   al menú y que **Learn to play** solo aparece al inicio.
3. Elegir otro ejercicio y cancelar el aviso de pérdida de progreso. Verificar que
   se conserva el mundo. Repetir y confirmar para arrancar el ejercicio en Drive.
4. En un arranque nuevo, comprobar que **Scenarios** abre los mismos ejercicios
   sin pedir confirmación, configurar terreno ni abrir el editor.

Maven empaqueta los tres ficheros de [scenarios](../../../scenarios/) como recursos
de core. Probar también el lanzamiento desde otro directorio.

| Fichero | Acción | Resultado esperado |
| --- | --- | --- |
| [01-drive.ltr](../../../scenarios/01-drive.ltr) | Pulsar ↑ una vez. Al avanzar, pulsar ↓ una vez. | A arranca hacia la derecha y se detiene antes del final de la vía. |
| [02-stop.ltr](../../../scenarios/02-stop.ltr) | Dejar los mandos libres. | A frena en el sensor de la derecha y se queda allí. |
| [03-shuttle.ltr](../../../scenarios/03-shuttle.ltr) | Observar la ida, la vuelta y la siguiente salida. | A invierte la marcha en ambos extremos del recorrido. |

Para comprobar que se entiende el programa, pedir que se alargue la espera en un
solo extremo. En el editor (`p`), pestaña Programming, cambiar el primer `wait 2` a `wait 5`, elegir
**Rebuild world** (sustituye el mundo actual), pulsar `d` y comparar las dos paradas. No hace falta exportar el cambio.

## Observación

Dar primero el objetivo de mover y detener A sin indicar qué menú abrir.
Cronometrar desde la portada. Anotar por separado el tiempo hasta encontrar
el escenario, hasta el primer movimiento y hasta la parada. Si la persona se
atasca, registrar qué esperaba que ocurriera y qué pista permitió continuar.
Distinguir los intentos con ayuda de los que completó por su cuenta.

[StarterScenarioTest](../../../core/src/test/java/letrain/command/StarterScenarioTest.java)
comprueba la sintaxis, la separación y recomposición de las pestañas y el movimiento
en el motor. La selección de archivos, el foco, las teclas y la visibilidad de la
locomotora requieren comprobación en cada cliente.
