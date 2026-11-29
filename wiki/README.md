# Wiki source · Fuente de la wiki

**English** · [Español](#español)

Every page of the project wiki lives here as plain Markdown, in both languages, so it is
versioned next to the code and read straight from the repository:

```
wiki/
├── README.md     this file (not published)
├── publish.sh    pushes en/ and es/ to the GitHub wiki
├── en/           English pages + _Sidebar.md
└── es/           Spanish pages (-es suffix) + _Sidebar.md
```

| Folder | Pages |
|---|---|
| `en/` | `Home`, `Installation`, `Commands`, `Permissions`, `Configuration`, `Casino-World`, `Languages`, `Games-Solo`, `Games-Group`, `Item-Bets`, `Poker`, `Fairness`, `Economy`, `Troubleshooting`, `Development` |
| `es/` | `Home-es`, `Instalacion-es`, `Comandos-es`, `Permisos-es`, `Configuracion-es`, `Mundo-Casino-es`, `Idiomas-es`, `Juegos-Solo-es`, `Juegos-Grupo-es`, `Apuestas-Items-es`, `Poker-es`, `Justicia-es`, `Economia-es`, `Problemas-es`, `Desarrollo-es` |

The filenames are exactly the page names GitHub wants. GitHub ignores folders when it
names wiki pages, so every filename must stay unique across `en/` and `es/` (hence the
`-es` suffix). GitHub shows a single sidebar for the whole wiki: `en/_Sidebar.md` lists
both languages and is the one published; `es/_Sidebar.md` is the Spanish index for
reading the folder here. After a push, GitHub needs a wiki page rebuilt to refresh the sidebar:
open any page, edit it and save, or run `/wiki` equivalents if your tooling supports it.

## Making the GitHub wiki tab appear

The wiki of a repository is a separate git repository (`MultiverseGambling.wiki.git`) which
GitHub only creates once the feature is on **and** the first page exists:

1. Open the repository on GitHub → **Settings** → **Features** → tick **Wikis**.
2. Open the **Wiki** tab and click **Create the first page** (write anything, for example
   `Home`, and save). GitHub creates the wiki git repository.
3. Publish these files:

```bash
bash wiki/publish.sh
```

The script clones the wiki repository, replaces its pages with `en/` and `es/` (deleted
pages disappear too), commits and pushes. Run it again whenever you edit a page here.

## Where the links point

The README and the wiki pages link to each other by relative path (`wiki/en/Casino-World.md`),
so everything works from the repository view even before the wiki tab is enabled. Once the
wiki tab exists, the same pages are also reachable as
`https://github.com/SlimefunNewHorizons/MultiverseGambling/wiki/<Page>`.

## Language switch

Every page starts with a link to its counterpart (`English · Español`), and the sidebar lists
both language groups, so readers can jump between them from anywhere.

---

# Español

Cada página de la wiki del proyecto vive aquí como Markdown plano, en los dos idiomas, así
que queda versionada junto al código y se lee directamente desde el repositorio (ver la tabla
de arriba).

Las páginas en inglés están en `en/` y las de español en `es/`. Los nombres de archivo son
exactamente los nombres de página que quiere GitHub. GitHub ignora las carpetas al nombrar
las páginas, así que cada nombre debe ser único entre `en/` y `es/` (de ahí el sufijo `-es`).
GitHub muestra una sola barra lateral para toda la wiki: se publica `en/_Sidebar.md`, que
lista los dos idiomas; `es/_Sidebar.md` es el índice en español para leer la carpeta aquí.

## Hacer que aparezca la pestaña Wiki de GitHub

La wiki de un repositorio es un repositorio git aparte (`MultiverseGambling.wiki.git`) que
GitHub solo crea cuando la función está activada **y** existe la primera página:

1. Abre el repositorio en GitHub → **Settings** → **Features** → marca **Wikis**.
2. Abre la pestaña **Wiki** y pulsa **Create the first page** (escribe cualquier cosa, por
   ejemplo `Home`, y guarda). GitHub crea el repositorio de la wiki.
3. Publica estos archivos:

```bash
bash wiki/publish.sh
```

El script clona el repositorio de la wiki, reemplaza sus páginas por `en/` y `es/` (las
páginas borradas también desaparecen), hace commit y las sube. Vuelve a ejecutarlo cada vez que edites una página aquí.

## A dónde apuntan los enlaces

El README y las páginas de la wiki se enlazan entre sí por ruta relativa
(`wiki/es/Mundo-Casino-es.md`), así que todo funciona desde la vista del repositorio incluso
antes de activar la pestaña. Cuando la pestaña exista, las mismas páginas también están en
`https://github.com/SlimefunNewHorizons/MultiverseGambling/wiki/<Pagina>`.

## Cambio de idioma

Cada página empieza con un enlace a su pareja (`English · Español`), y la barra lateral lista
los dos grupos de idioma, así que el lector salta de uno a otro desde cualquier sitio.
