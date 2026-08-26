# -*- coding: utf-8 -*-
"""Genera CategoryMapping.kt dalle regole di tools/categorizza_storico.py.

Le regole sono state ricavate leggendo i commenti di 1.503 spese reali e
verificate: la ripartizione torna 1503 su 1503. Riscriverle a mano in Kotlin
significherebbe crearne una seconda copia destinata a divergere, quindi si
generano.
"""
import io, os, re, sys, unicodedata

sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'tools', 'categorizza_storico.py')
OUT = os.path.join(
    ROOT, 'core', 'src', 'commonMain', 'kotlin', 'it', 'mybudget', 'core',
    'importer', 'CategoryMapping.kt',
)

# Esegue solo le definizioni, senza la parte che legge il foglio.
src = io.open(SRC, encoding='utf-8').read()
src = src.split('tree = collections.defaultdict')[0]
src = '\n'.join(l for l in src.split('\n')
                if 'TextIOWrapper' not in l and 'load_workbook' not in l and not l.startswith('rs = ['))
src = src.replace("      for r in wb['Spese'].iter_rows(min_row=3, values_only=True) if r[0]]", "")
g = {}
exec(compile(src, 'regole', 'exec'), g)


def slug(text):
    n = unicodedata.normalize('NFKD', text).encode('ascii', 'ignore').decode()
    return re.sub(r'[^a-zA-Z0-9]+', '-', n).strip('-').lower()


def kt(s):
    return '"%s"' % s.replace('\\', '\\\\').replace('"', '\\"')


def keys_of(rules):
    """Da [(nome, [regex compilate])] a [(nome, [parole])]."""
    out = []
    for name, patterns in rules:
        parole = [p.pattern.replace('\\', '') for p in patterns]
        parole = [w for w in parole if w]
        out.append((name, parole))
    return out


DIRECT = g['DIRECT']
ONLINE = g['ONLINE']
SHOP = g['SHOP']
DELIVERY = g['DELIVERY_KEYS']

STORE_TAGS = {
    'Amazon': 'amazon', 'Amazon (family)': 'amazon', 'Temu': 'temu',
    'AliExpress': 'aliexpress', 'eBay': 'ebay',
}

lines = []
w = lines.append
w('package it.mybudget.core.importer')
w('')
w('/**')
w(' * Dove finisce ogni categoria del vecchio sistema nel nuovo albero.')
w(' *')
w(" * Generato da tools/genera_mappatura.py: le regole vengono dall'analisi dei")
w(' * commenti di 1.503 spese reali, e la ripartizione e\' verificata completa.')
w(' * Non modificare a mano, altrimenti Kotlin e Python direbbero cose diverse.')
w(' *')
w(' * Le parole chiave si cercano nel commento del movimento, che nello storico')
w(' * e\' compilato nel 98% dei casi ed e\' molto piu\' informativo della categoria.')
w(' */')
w('object CategoryMapping {')
w('')
w('    data class Target(val slug: String, val tags: List<String> = emptyList())')
w('')
w('    /** I negozi online: la categoria vera si ricava dal commento, il negozio diventa tag. */')
w('    private val storeTags: Map<String, String> = mapOf(')
for k, v in STORE_TAGS.items():
    w('        %s to %s,' % (kt(k), kt(v)))
w('    )')
w('')
w('    private val familyTags: Map<String, String> = mapOf(%s to %s)'
  % (kt('Amazon (family)'), kt('famiglia')))
w('')
w('    private val deliveryKeywords: List<String> = listOf(%s)'
  % ', '.join(kt(d) for d in DELIVERY))
w('')

# --- regole per i negozi online: commento -> categoria vera
w('    /** Per gli acquisti online: dal prodotto scritto nel commento alla categoria. */')
w('    private val onlineRules: List<Pair<String, List<String>>> = listOf(')
n_online = 0
for name, patterns in keys_of(ONLINE):
    fam, _, sub = name.partition('|')
    target = slug(fam) + ('-' + slug(sub) if sub else '')
    w('        %s to listOf(%s),' % (kt(target), ', '.join(kt(k) for k in patterns)))
    n_online += len(patterns)
w('    )')
w('')

# --- regole per categoria di origine: commento -> sottocategoria
w('    /** Per ogni categoria di origine, come scegliere la sottocategoria. */')
w('    private val subRules: Map<String, List<Pair<String, List<String>>>> = mapOf(')
n_direct = 0
for legacy, (fam, rules) in DIRECT.items():
    if legacy in SHOP:
        continue
    entries = []
    for name, parole in keys_of(rules):
        if not parole:
            continue
        target = slug(fam) + '-' + slug(name)
        entries.append('            %s to listOf(%s),' % (kt(target), ', '.join(kt(k) for k in parole)))
        n_direct += len(parole)
    if entries:
        w('        %s to listOf(' % kt(legacy))
        for e in entries:
            w(e)
        w('        ),')
w('    )')
w('')

# --- categoria di origine -> famiglia
w('    /** La famiglia in cui atterra ogni categoria di origine. */')
w('    private val families: Map<String, String> = mapOf(')
for legacy, (fam, _) in DIRECT.items():
    if legacy in SHOP:
        continue
    w('        %s to %s,' % (kt(legacy), kt(slug(fam))))
w('    )')
w('')

# --- entrate
INCOME = {
    'Rimborso': 'in-rimborsi', 'Rimborso spese mensili': 'in-rimborsi',
    'Rimborso CRI': 'in-rimborsi', 'Rimborso acquisto famiglia da Amazon': 'in-rimborsi',
    'Rimborso Temu': 'in-rimborsi',
    'Fondi mensili': 'in-contributi-famiglia', 'Fondi extra': 'in-contributi-famiglia',
    'Budget': 'in-contributi-famiglia',
    'Regalo': 'in-regali-ricevuti',
    'Stipendio': 'in-redditi-stipendio', 'Borsa di studio': 'in-redditi-borsa-di-studio',
    'INPS': 'in-redditi-inps', 'Pubblica Amministrazione': 'in-redditi',
    'Premi sondaggi': 'in-premi-e-vincite', 'Vincita': 'in-premi-e-vincite',
    'Indennizzo assicurativo': 'in-premi-e-vincite',
    'Reso Amazon': 'in-resi-e-storni', 'Storno': 'in-resi-e-storni',
    'Reso merce': 'in-resi-e-storni', 'Bonus Temu': 'in-resi-e-storni',
    'Interessi': 'in-interessi',
    'Altro': 'in-altro',
}
w('    /** Le categorie di entrata, che si riducono a otto famiglie. */')
w('    private val incomeFamilies: Map<String, String> = mapOf(')
for k, v in INCOME.items():
    w('        %s to %s,' % (kt(k), kt(v)))
w('    )')
w('')
w('    const val UNCATEGORISED: String = "da-categorizzare"')
w('    const val OTHER_EXPENSE: String = "altro-non-categorizzato"')
w('    const val CASH_ADJUSTMENT: String = "altro-rettifiche-di-cassa"')
w('    const val DELIVERY: String = "delivery"')
w('    const val INCOME_FALLBACK: String = "in-altro"')
w('')
w('''    /**
     * @param legacyCategory la categoria scritta nel file di origine
     * @param income vero per le entrate
     * @param note il commento, che spesso dice molto piu' della categoria
     */
    fun target(legacyCategory: String, income: Boolean, note: String = ""): Target {
        val nota = note.lowercase()

        if (income) {
            return Target(incomeFamilies[legacyCategory] ?: INCOME_FALLBACK)
        }

        // Un delivery scritto nel commento vince sulla categoria: nel vecchio
        // sistema finiva fra i ristoranti perche' non c'era altro posto.
        deliveryKeywords.firstOrNull { nota.contains(it) }?.let { operatore ->
            return Target(DELIVERY, listOf(operatore.replace(" ", "")))
        }

        storeTags[legacyCategory]?.let { tagNegozio ->
            val tags = buildList {
                add(tagNegozio)
                familyTags[legacyCategory]?.let { add(it) }
            }
            val vera = onlineRules.firstOrNull { (_, parole) -> parole.any { nota.contains(it) } }
            // Quando il commento dice solo "Acquisto Amazon" non c'e' niente da
            // dedurre: la riga va in una lista di lavoro invece che in una
            // categoria indovinata a caso.
            return Target(vera?.first ?: UNCATEGORISED, tags)
        }

        if (legacyCategory == "Altro" && nota.startsWith("perdita")) {
            return Target(CASH_ADJUSTMENT)
        }

        val famiglia = families[legacyCategory] ?: return Target(OTHER_EXPENSE)
        val sotto = subRules[legacyCategory]
            ?.firstOrNull { (_, parole) -> parole.any { nota.contains(it) } }
            ?.first
        return Target(sotto ?: famiglia)
    }''')
w('}')

io.open(OUT, 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
print('CategoryMapping.kt scritto')
print('  %d categorie di origine, %d parole chiave per gli acquisti online,'
      % (len([k for k in DIRECT if k not in SHOP]), n_online))
print('  %d parole chiave per le sottocategorie, %d categorie di entrata'
      % (n_direct, len(INCOME)))
