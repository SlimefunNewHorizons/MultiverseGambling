# Azar verificable

[English](Fairness) · **Español**

Cada tirada que decide dinero sale de `FairnessService`, y cualquiera puede recalcularla
después.

## La idea

```
tirada = HMAC-SHA256(secretoDelServidor, semillaDelJugador:nonce:cursor)
```

- El **secreto del servidor** se genera al arrancar y **su hash se publica** antes de que juegues.
  Mientras el secreto está activo no puedes conocer las tiradas, pero el hash publicado
  compromete al servidor con ellas.
- La **semilla de cliente** es tuya. Puedes ponerle cualquier texto con
  `/mvgam verify <texto>`, así el servidor no puede elegir un resultado después de ver tu
  apuesta.
- El **nonce** cuenta las tiradas emitidas, y el **cursor** separa los varios valores aleatorios
  que un mismo juego puede necesitar.

El secreto rota cada `fairness.rotate-every-hours` (24 por defecto), en cada reinicio y cuando
un administrador usa `/mvgam verify rotate`. Entonces se revela el anterior: el hash que te
mostraron antes coincide ahora con el secreto que puedes leer, y cualquiera puede rehacer las
cuentas y comprobar que no se cambió nada.

## Auditar

```
/mvgam verify
```

Muestra el hash del secreto actual, el secreto anterior (cuando ya rotó), el hash que dejó ese
secreto anterior, tu semilla de cliente y cuántas tiradas se han emitido en esta sesión.

```
/mvgam verify mi-texto-de-suerte
```

Cambia tu semilla de cliente. Hazlo cuando quieras; el cambio se aplica a las tiradas
posteriores.

```
/mvgam verify history
/mvgam verify history house
```

Lista tus últimas 10 tiradas (o las de la casa, que deciden las rondas en grupo): nonce, hora,
resultado, semilla de cliente y hash del secreto que las hizo, seguido de los últimos secretos
revelados. Cuando el secreto de una tirada sale, recalcúlala: `HMAC_SHA256(secreto, semilla:nonce:0)`,
toma los 4 primeros bytes como número sin signo y divide entre 2^32.

## Reglas que cumple el servicio

- **La tirada es uniforme.** 100.000 tiradas repartidas en 10 cubos caen al 10% cada uno, y la
  suite comprueba exactamente eso.
- **Es determinista.** El mismo secreto, semilla, nonce y cursor dan siempre la misma tirada, que
  es lo que hace posible la auditoría.
- **El dinero nunca usa el azar de las animaciones.** El `Rng` normal solo pinta ruletas y
  rodillos; el resultado que paga sale siempre del servicio verificable.
- **Las rondas en grupo también son auditables.** Se atribuyen a la identidad fija del casino
  (UUID cero), así que una bomba caliente o una carrera se pueden recalcular paso a paso.
- **Se puede desactivar, pero no es recomendable.** `fairness.provably-fair: false` hace que el
  plugin use el generador normal; la auditoría entonces no puede demostrar nada.

## Qué no hace

Verificable no significa que la casa no pueda ganar: la ventaja está en las tablas de premios y
está documentada (ver [Retornos reales](https://github.com/SlimefunNewHorizons/MultiverseGambling/blob/main/README.es.md#retornos-reales)).
Lo que demuestra es que **los resultados son los que implica la tabla publicada**, y que a un
jugador no se le puede dar una tirada peor que a otro.
