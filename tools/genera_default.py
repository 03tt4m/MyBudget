# -*- coding: utf-8 -*-
"""Genera DefaultCategories.kt dall'albero calcolato sui dati storici.

L'albero vive in tree.json, prodotto da tools/categorizza_storico.py: cosi'
le categorie con cui l'app nasce sono esattamente quelle concordate, e non
una seconda lista scritta a mano che prima o poi divergera'.
"""
import io, json, os, re, sys, unicodedata
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')

OUT = r"C:\Users\matte\Desktop\MyBudget\core\src\commonMain\kotlin\it\mybudget\core\setup\DefaultCategories.kt"
rows = json.load(open('tree.json', encoding='utf-8'))

SKIP_SUB = {'Non specificato'}

ICONS = {
    'Alimentari': 'cart', 'Bar e ristoranti': 'cup', 'Delivery': 'scooter',
    'Trasporti': 'train', 'Mezzi di trasporto': 'car', 'Casa': 'home',
    'Salute': 'health', 'Tecnologia': 'chip', 'Abbigliamento e Attrezzatura': 'shirt',
    'Cura della persona': 'sparkle', 'Parrucchiere e barbiere': 'scissors',
    'Attività sportiva': 'dumbbell', 'Svago': 'ticket', 'Istruzione': 'book',
    'Telefonia e Internet': 'phone', 'Abbonamenti digitali': 'play',
    'Regali e altre persone': 'gift', 'Volontariato CRI': 'cross',
    'Burocrazia e finanza': 'stamp', 'Viaggi': 'plane', 'Assicurazioni': 'shield',
    'Da categorizzare': 'question', 'Altro': 'dots',
}
COLORS = {
    'Alimentari': '#2F7A4F', 'Bar e ristoranti': '#B4762B', 'Delivery': '#C25E3A',
    'Trasporti': '#2C6E8F', 'Mezzi di trasporto': '#4A5D75', 'Casa': '#7A5A3A',
    'Salute': '#B03A47', 'Tecnologia': '#3F5BA9', 'Abbigliamento e Attrezzatura': '#8A5FA8',
    'Cura della persona': '#C06A8E', 'Parrucchiere e barbiere': '#96547A',
    'Attività sportiva': '#3E8E7E', 'Svago': '#C8963E', 'Istruzione': '#5B7A9E',
    'Telefonia e Internet': '#4E8AA8', 'Abbonamenti digitali': '#7E5CB7',
    'Regali e altre persone': '#C1553F', 'Volontariato CRI': '#A32E2E',
    'Burocrazia e finanza': '#6B6F76', 'Viaggi': '#2E8B90', 'Assicurazioni': '#5C6E4A',
    'Da categorizzare': '#8A8F98', 'Altro': '#77787B',
}

INCOME = [
    ('Rimborsi', 'refund', '#2F7A4F', []),
    ('Contributi famiglia', 'family', '#3E8E7E', []),
    ('Redditi', 'wallet', '#2C6E8F', ['Stipendio', 'Borsa di studio', 'INPS']),
    ('Regali ricevuti', 'gift', '#C1553F', []),
    ('Premi e vincite', 'trophy', '#C8963E', []),
    ('Resi e storni', 'undo', '#7A5A3A', []),
    ('Interessi', 'percent', '#5B7A9E', []),
    ('Altro', 'dots', '#77787B', []),
]

TAGS = [
    ('amazon', '#E8912D'), ('temu', '#F26B21'), ('aliexpress', '#D8262C'),
    ('ebay', '#3665F3'), ('deliveroo', '#00CCBC'), ('glovo', '#F2C200'),
    ('justeat', '#F36805'), ('famiglia', '#6B8E5A'),
]


def slug(text):
    n = unicodedata.normalize('NFKD', text).encode('ascii', 'ignore').decode()
    n = re.sub(r'[^a-zA-Z0-9]+', '-', n).strip('-').lower()
    return n


def esc(s):
    return s.replace('\\', '\\\\').replace('"', '\\"')


# ricompone l'albero delle uscite
families = []
for lvl, name, cnt, amt in rows:
    if lvl == 1:
        families.append((name, []))
    elif name not in SKIP_SUB:
        families[-1][1].append(name)

lines = []
lines.append('package it.mybudget.core.setup')
lines.append('')
lines.append('/**')
lines.append(' * Le categorie con cui il registro nasce.')
lines.append(' *')
lines.append(' * Generato da tools/genera_default.py a partire dall\'albero calcolato')
lines.append(' * sulle 1.503 spese storiche: non e\' una lista inventata, e\' quella che')
lines.append(' * i dati hanno prodotto. Restano tutte modificabili dall\'utente.')
lines.append(' *')
lines.append(' * Gli identificatori sono slug stabili e non UUID casuali: cosi\' due')
lines.append(' * dispositivi che creano il registro in momenti diversi non si')
lines.append(' * ritrovano con due alberi duplicati da riconciliare.')
lines.append(' */')
lines.append('data class DefaultCategory(')
lines.append('    val id: String,')
lines.append('    val name: String,')
lines.append('    val parentId: String? = null,')
lines.append('    val icon: String? = null,')
lines.append('    val color: String? = null,')
lines.append(')')
lines.append('')
lines.append('data class DefaultTag(val id: String, val name: String, val color: String)')
lines.append('')
lines.append('object DefaultCategories {')
lines.append('')
lines.append('    val expense: List<DefaultCategory> = listOf(')

n_fam = n_sub = 0
for famname, subs in families:
    fid = slug(famname)
    icon = ICONS.get(famname, 'dots')
    color = COLORS.get(famname, '#77787B')
    lines.append('        DefaultCategory("%s", "%s", null, "%s", "%s"),'
                 % (fid, esc(famname), icon, color))
    n_fam += 1
    for sub in subs:
        lines.append('        DefaultCategory("%s-%s", "%s", "%s"),'
                     % (fid, slug(sub), esc(sub), fid))
        n_sub += 1
lines.append('    )')
lines.append('')
lines.append('    val income: List<DefaultCategory> = listOf(')
n_inc = 0
for name, icon, color, subs in INCOME:
    iid = 'in-' + slug(name)
    lines.append('        DefaultCategory("%s", "%s", null, "%s", "%s"),' % (iid, esc(name), icon, color))
    n_inc += 1
    for sub in subs:
        lines.append('        DefaultCategory("%s-%s", "%s", "%s"),' % (iid, slug(sub), esc(sub), iid))
        n_inc += 1
lines.append('    )')
lines.append('')
lines.append('    val tags: List<DefaultTag> = listOf(')
for name, color in TAGS:
    lines.append('        DefaultTag("tag-%s", "%s", "%s"),' % (slug(name), esc(name), color))
lines.append('    )')
lines.append('')
lines.append('    private const val CASH_ADJUSTMENT_SLUG: String = "altro-rettifiche-di-cassa"')
lines.append('    private const val UNCATEGORISED_SLUG: String = "da-categorizzare"')
lines.append('')
lines.append('    /** La categoria su cui atterrano le rettifiche di cassa. */')
lines.append('    fun cashAdjustmentId(ledgerId: String): String =')
lines.append('        it.mybudget.core.Ids.scoped(ledgerId, CASH_ADJUSTMENT_SLUG)')
lines.append('')
lines.append('    /** Dove finiscono gli acquisti importati senza dettaglio sufficiente. */')
lines.append('    fun uncategorisedId(ledgerId: String): String =')
lines.append('        it.mybudget.core.Ids.scoped(ledgerId, UNCATEGORISED_SLUG)')
lines.append('}')

os.makedirs(os.path.dirname(OUT), exist_ok=True)
io.open(OUT, 'w', encoding='utf-8', newline='\n').write('\n'.join(lines) + '\n')
print("DefaultCategories.kt: %d famiglie di uscita, %d sottocategorie, %d voci di entrata, %d tag"
      % (n_fam, n_sub, n_inc, len(TAGS)))
