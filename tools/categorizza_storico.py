# -*- coding: utf-8 -*-
import openpyxl, collections, sys, io, re, json
sys.stdout = io.TextIOWrapper(sys.stdout.buffer, encoding='utf-8', errors='replace')
wb = openpyxl.load_workbook(r"C:\Users\matte\Documents\Quick Share\2026_08_26_15_53_41_784944.xlsx", data_only=True)
rs = [(r[1], float(r[3]), (r[10] or '').strip())
      for r in wb['Spese'].iter_rows(min_row=3, values_only=True) if r[0]]


def R(name, keys):
    return (name, [re.compile(re.escape(k), re.I) for k in keys])


def first(rules, c):
    return next((n for n, ks in rules if any(k.search(c) for k in ks)), None)


DELIVERY_KEYS = ['deliveroo', 'glovo', 'just eat', 'justeat']

BAR = [R('Fast food', ['mcdonald', 'mc drive', 'mc donald', 'burger king', 'popeyes', 'kfc', 'subway',
                       'five guys', 'jack in the box', 'in-n-out', 'kebab', 'american graffiti',
                       'old wild west', 'roadhouse', 'autogrill']),
       R('Pizzeria', ['pizz']),
       R('Sushi e etnico', ['sushi', 'cinese', 'messicano', 'giappones', 'wok', 'ramen', 'poke']),
       R('Gelateria e pasticceria', ['gelat', 'pasticc', 'cornetto', 'crepe', 'waffle', 'donut',
                                     'krapfen', 'bakery', 'uova e farina', 'torta']),
       R('Caffetteria', ['caff', 'colazione', 'cappuccino', 'starbucks', 'frappuccino', 'spremuta',
                         'merenda', 'snack', 'brioche']),
       R('Aperitivi e drink', ['drink', 'aperitiv', 'spritz', 'birr', 'cocktail', 'pub', 'vino', 'shot']),
       R('Mensa universitaria', ['universit', 'polimi', 'unicam', 'mensa', 'umu', 'campus']),
       R('Ristorante', ['ristorante', 'cena', 'pranzo', 'trattoria', 'osteria', 'menu', 'tavola',
                        'picca', 'piabe'])]

ALI = [R('Spesa supermercato', ['spesa', 'eurospin', 'penny', 'coop', 'superconti', 'conad', 'aldi',
                                'dia', 'mercadona', 'carrefour', 'lidl', 'esselunga', 'cino'])]

TRA = [R('Aereo', ['volo', 'aereo', 'ryanair', 'wizz', 'easyjet', 'vueling']),
       R('Treno', ['treno', 'trenitalia', 'italo', 'renfe', 'cercan', 'biglietto', 'biglietti']),
       R('Bus, tram e metro', ['tram', 'metro', 'bus', 'tper', 'marconi express', 'autobus', 'bono']),
       R('Taxi e monopattini', ['taxi', 'bird', 'monopattino', 'uber', 'cabify'])]

MEZ = [R('Carburante', ['pieno', 'benzina', 'rifornimento', 'gasolio', 'diesel', 'carburante']),
       R('Parcheggi e pedaggi', ['parcheggio', 'autostrada', 'pedaggio', 'telepass', 'park']),
       R('Manutenzione e lavaggio', ['autolavaggio', 'lavaggio', 'tagliando', 'gomme', 'revisione', 'officina']),
       R('Ricambi e accessori', ['tergicristall', 'specchietto', 'raschietto'])]

SAL = [R('Ottica', ['grandvision', 'occhiali', 'lenti', 'contatto']),
       R('Farmacia', ['farmacia', 'amoxicillina', 'ibuprofene', 'paracetamolo', 'probiotici',
                      'vitamina', 'tampone', 'integrat']),
       R('Fisioterapia', ['tecar', 'fisioterap', 'sedute', 'massagg']),
       R('Visite ed esami', ['visita', 'certificato', 'medico', 'analisi', 'esame', 'dentist', 'rimozione'])]

SPO = [R('Palestra e piscina', ['gym', 'palestra', 'abbonamento', 'piscina', 'ingressi', 'cus']),
       R('Integratori e sport drink', ['fit drink', 'integrat', 'proteine', 'creatina'])]

SVA = [R('Cinema', ['cinema']),
       R('Musei e attrazioni', ['museo', 'prado', 'palazzo', 'oceanograf', 'audioguide', 'ingress', 'biglietti']),
       R('Giochi e altro', ['biliardo', 'gioco', 'giochi'])]

DIG = [R('Streaming', ['netflix', 'prime', 'disney', 'spotify', 'now tv']),
       R('AI e software', ['claude', 'chatgpt', 'openai', 'copilot', 'office', 'adobe'])]

TEL = [R('SIM e ricariche', ['sim', 'ricarica', 'vodafone', 'iliad', 'llamaya', 'tim ']),
       R('Internet casa', ['fibra', 'adsl', 'internet casa', 'modem'])]

IST = [R('Tasse universitarie', ['tasse', 'unicam', 'universit', 'assicurazione']),
       R('Libri e materiale', ['libro', 'libri', 'fotocopie', 'papeler'])]

CRIR = [R('Quota associativa', ['quota', 'associativa']),
        R('Pasti in servizio', ['pranzo', 'pasto', 'spesa', 'servizio', '118'])]

CASA = [R('Casalinghi e arredamento', ['ikea', 'arredamento', 'mobili']),
        R('Prodotti per la pulizia', ['pulizia', 'detersiv'])]

ABB = [R('Scarpe', ['scarpe', 'sneaker', 'stivali', 'ciabatte']),
       R('Intimo', ['intimo', 'mutande', 'calzini', 'slip', 'boxer']),
       R('Altro', ['zaino', 'camel back', 'torcia frontale', 'moschettoni', 'anti zecche',
                   'anti zanzare', 'campeggio', 'scarponi', 'lacci']),
       R('Accessori', ['cintura', 'borsa', 'pochette', 'cappello', 'portafogl'])]

ONLINE = [
    R('Tecnologia|Audio', ['cuffiett', 'cuffie', 'cassa bluetooth', 'bt450', 'redmi buds', 'galaxy buds']),
    R('Tecnologia|Informatica', ['ram corsair', 'scheda di rete', 'memoria usb', 'alimentatore', 'mouse',
                                 'notebook', 'router', 'decoder', 'tablet']),
    R('Tecnologia|Telefonia e accessori', ['vetrin', 'vetri protettiv', 'vetro protettiv', 'cover',
                                           'porta telefono', 'porta-telefono', 'powerbank', 'powebank',
                                           'cavi usb', 'caricatore', 'smartwatch', 'galaxy watch', 'custodia']),
    R('Assicurazioni|', ['assicurazion']),
    R('Casa|Elettrodomestici', ['piastra a induzione', 'ventilatore', 'aspirapolvere', 'lavatrice',
                                'bilancia', 'moka', 'caraffa', 'filtri acqua']),
    R('Casa|Biancheria', ['asciugaman', 'lenzuol', 'cesto biancheria', 'tappeti bagno', 'mollette bucato']),
    R('Casa|Manutenzione e utensili', ['zanzariera', 'insetticida', 'ganci muro', 'stoviglie',
                                       'multi-tool', 'robin']),
    R('Casa|Casalinghi e arredamento', ['cuscini e', 'ombrello']),
    R('Mezzi di trasporto|Ricambi e accessori', ['tergicristall', 'raschietto ghiaccio', 'specchietto',
                                                'lancia y', 'citroen', 'catena bicicletta']),
    R('Attività sportiva|Integratori e sport drink', ['creatina', 'caseina', 'proteine', 'integrator',
                                                      'shaker', 'magnesio', 'potassio', 'multicentrum']),
    R('Attività sportiva|Attrezzatura', ['elastici', 'corda da saltare', 'cintura palestra',
                                         'lucchetto palestra', 'ginocchiera', 'elettrostimolatore',
                                         'borraccia', 'ciabatte piscina', 'braccio']),
    R('Salute|Dispositivi', ['misuratore pressione', 'fonendoscopio', 'tagliapillole', 'lavaggi nasali',
                             'clistere', 'spugna in silicone']),
    R('Salute|Farmacia', ['colluttorio', 'connettivin', 'cicaplast', 'crema lenitiva', 'saugella',
                          'spazzola lingua', 'condoms', 'lubrificante']),
    R('Cura della persona|Rasatura', ['rasoio', 'rasoi', 'lamette', 'oneblade', 'schiuma da barba',
                                      'testina rasoio', 'depilatori', 'depilatoria', 'strisce depilat']),
    R('Cura della persona|Skincare', ['skincare', 'siero viso', 'detergente viso', 'tonico',
                                      'crema idratante', 'maschera garnier', 'black mask',
                                      'pietra pomice', 'antitraspirante']),
    R('Cura della persona|Igiene', ['assorbenti', 'spazzolino', 'profumatore armadio',
                                    'mascherina per dormire', 'matita pelle']),
    R('Abbigliamento e Attrezzatura|Intimo', ['mutande', 'calvin klein', ' ck', 'calzini']),
    R('Abbigliamento e Attrezzatura|Accessori', ['cintura rossa']),
    R('Abbigliamento e Attrezzatura|Altro', ['zaino', 'camel back', 'torcia frontale', 'moschettoni',
                                             'anti zecche', 'anti zanzare', 'campeggio', 'scarponi', 'lacci']),
    R('Istruzione|Libri e materiale', ['cancelleria', 'calcolatrice', 'metro da sarta', 'libro', 'libri']),
    R('Alimentari|Altro cibo', ['frutta secca']),
    R('Abbonamenti digitali|Streaming', ['amazon prime']),
    R('Telefonia e Internet|SIM e ricariche', ['sim ']),
    R('Regali e altre persone|Regali', ['regalo', 'bomboniere']),
    R('Altro|Non categorizzato', ['portadocumenti', 'cctv', 'fototessere'])]

SHOP = {'Amazon', 'Amazon (family)', 'Temu', 'AliExpress', 'eBay'}

DIRECT = {
    'Telefonia e Internet': ('Telefonia e Internet', TEL),
    'Salute': ('Salute', SAL),
    'Parrucchiere': ('Parrucchiere e barbiere', []),
    'Prodotti per cura della persona': ('Cura della persona', [R('Cosmetici e profumi', [''])]),
    'Vestiti e Accessori': ('Abbigliamento e Attrezzatura', ABB),
    'CRI': ('Volontariato CRI', CRIR),
    'Servizi Digitali': ('Abbonamenti digitali', DIG),
    'Svago': ('Svago', SVA),
    'Attività fisica': ('Attività sportiva', SPO),
    'Istruzione': ('Istruzione', IST),
    'Affitto': ('Casa', [R('Affitto', [''])]),
    'Casa': ('Casa', CASA),
    'Prodotti per la pulizia della casa': ('Casa', [R('Prodotti per la pulizia', [''])]),
    'Tecnologia': ('Tecnologia', []),
    'Viaggi': ('Viaggi', []),
    'Regali': ('Regali e altre persone', [R('Regali', [''])]),
    'Rimborsi': ('Regali e altre persone', [R('Anticipi per altri', [''])]),
    'Famiglia': ('Regali e altre persone', [R('Famiglia', [''])]),
    'Operazioni finanziarie e trasferimento denaro': ('Burocrazia e finanza', [R('Commissioni e operazioni', [''])]),
    'Pubblica Amministrazione': ('Burocrazia e finanza', [R('Pubblica Amministrazione', [''])]),
    'Bar e ristoranti': ('Bar e ristoranti', BAR),
    'Alimentari': ('Alimentari', ALI),
    'Trasporti': ('Trasporti', TRA),
    'Mezzi di trasporto': ('Mezzi di trasporto', MEZ),
    'Shopping': ('Altro', []),
}

tree = collections.defaultdict(lambda: collections.defaultdict(lambda: [0, 0.0]))


def add(fam, sub, amt):
    k = sub if sub else 'Non specificato'
    tree[fam][k][0] += 1
    tree[fam][k][1] += amt


for cat, amt, c in rs:
    if cat in SHOP:
        hit = first(ONLINE, c)
        if hit:
            f, s = hit.split('|')
            add(f, s or None, amt)
        else:
            add('Da categorizzare', 'Acquisti online senza dettaglio', amt)
    elif cat == 'Altro':
        if re.search(r'^perdita', c, re.I):
            add('Altro', 'Rettifiche di cassa', amt)
        elif re.search(r'fototessere|raccomandata|disdetta|carta socio|carta esn|buste lettera', c, re.I):
            add('Burocrazia e finanza', 'Documenti e spedizioni', amt)
        elif re.search(r'grandvision', c, re.I):
            add('Salute', 'Ottica', amt)
        else:
            add('Altro', 'Non categorizzato', amt)
    elif cat == 'Bar e ristoranti' and any(k in c.lower() for k in DELIVERY_KEYS):
        add('Delivery', None, amt)   # l'operatore e' un tag, non una sottocategoria
    elif cat in DIRECT:
        fam, rules = DIRECT[cat]
        add(fam, first(rules, c) if rules else None, amt)
    else:
        add('Altro', 'Non categorizzato', amt)

tot_c = sum(v[0] for f in tree.values() for v in f.values())
tot_a = sum(v[1] for f in tree.values() for v in f.values())
print("=== ALBERO FINALE - %d movimenti, %s EUR ===\n" % (tot_c, format(tot_a, ',.0f')))
rows = []
for fam in sorted(tree, key=lambda f: -sum(v[1] for v in tree[f].values())):
    fc = sum(v[0] for v in tree[fam].values())
    fa = sum(v[1] for v in tree[fam].values())
    print("%-34s %5d %10s EUR" % (fam, fc, format(fa, ',.0f')))
    rows.append([1, fam, fc, round(fa)])
    for sub in sorted(tree[fam], key=lambda s: -tree[fam][s][1]):
        c, a = tree[fam][sub]
        print("   |- %-30s %5d %10s EUR" % (sub, c, format(a, ',.0f')))
        rows.append([2, sub, c, round(a)])
print("\nVERIFICA: %d / 1503 -> %s" % (tot_c, 'OK' if tot_c == 1503 else 'ERRORE'))
json.dump(rows, open('tree.json', 'w', encoding='utf-8'), ensure_ascii=False)
