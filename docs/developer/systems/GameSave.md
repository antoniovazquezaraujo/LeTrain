# Guardado de partidas

Ambos clientes llaman a `GameSaveService.save`. El servicio serializa el mismo JSON de
siempre en un temporal único junto al destino. Si el destino es un enlace simbólico,
resuelve primero el fichero existente para conservar el enlace. Un enlace roto da error.

Tras cerrar la escritura, el servicio solicita un reemplazo atómico. Si falla la
escritura o el sistema de archivos rechaza el movimiento, intenta retirar el temporal,
registra el error y devuelve `false`. Ambos clientes muestran **Save Error**.
Se necesita permiso de escritura en la carpeta. La operación sustituye el fichero,
por lo que los permisos del nuevo archivo corresponden al temporal.

El reemplazo evita exponer JSON parcial. No garantiza persistencia ante un corte
eléctrico. Si se termina el proceso antes del reemplazo, puede quedar un fichero
`.letrain-*.tmp` en la carpeta.
