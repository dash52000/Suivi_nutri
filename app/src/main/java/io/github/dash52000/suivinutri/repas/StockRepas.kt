package io.github.dash52000.suivinutri.repas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate

/** `repas.json` vient d'une version de l'appli plus récente que celle-ci : on ne le lit pas (et on ne l'écrase pas). */
class VersionInconnue(val version: Int) : Exception("repas.json en version $version : plus récent que cette appli.")

/** `repas.json` n'est pas du JSON valide ou n'a pas la forme attendue. Le fichier n'est pas modifié. */
class FormatIllisible(cause: Throwable) : Exception("repas.json illisible : ${cause.message}", cause)

/** Réglages du tirage : graine fixe (créée une fois), table des π en vigueur, jour du dernier recalcul de Neyman. */
data class ReglagesTirage(
    val graine: Long? = null,
    val probas: Map<Strate, Double>? = null,
    val dernierRecalcul: LocalDate? = null,
)

data class ContenuRepas(
    val reglages: ReglagesTirage = ReglagesTirage(),
    val phrases: List<PhraseRepas> = emptyList(),
    val tirages: List<TirageMoment> = emptyList(),
    val extractions: List<Extraction> = emptyList(),
    /** Lot 5 A : réponses de Damien aux propositions de facteur de portion, de la plus ancienne à la plus récente. */
    val decisions: List<DecisionFacteur> = emptyList(),
) {
    /** Les facteurs en vigueur : la dernière adoption de chaque classe, sinon le départ. */
    fun facteurs(): FacteursQuantite {
        fun dernier(q: Quantite) = decisions.lastOrNull { it.quantite == q && it.adopte }?.valeur
        return FacteursQuantite(dernier(Quantite.PETITE) ?: Quantite.PETITE.facteur, dernier(Quantite.GROSSE) ?: Quantite.GROSSE.facteur)
    }
}

/**
 * Stockage des phrases, tirages et extractions dans `repas.json` (architecture section 3).
 *
 * Comme `Journal` : petit volume (~1 500 phrases par an), fichier lu et écrit en entier, écriture atomique (fichier
 * temporaire synchronisé puis renommage). Reçoit un [File], pas le `Context` : testable sans Android.
 *
 * - Clés naturelles : phrase = id (UUID) ; tirage = (jour, moment) ; extraction = (phraseId, versionPrompt,
 *   versionCiqual). Écrire une clé existante la remplace.
 * - Plusieurs extractions d'une même phrase peuvent coexister (prompt ou table CIQUAL changés) : la plus récente fait foi.
 * - Aliments et boissons ne sont jamais stockés à part : ils se relisent depuis `jsonBrut` + CIQUAL.
 * - Le fichier porte `version` (absent = 1). Une version plus récente lève [VersionInconnue] sans rien écrire.
 * - Les clés API n'ont aucun lien avec ce fichier : elles restent dans `CoffreCles`.
 * - Sortie déterministe (listes triées) : deux sauvegardes du même contenu sont identiques octet pour octet.
 */
class StockRepas(private val fichier: File) {

    // ---------- Lecture ----------

    @Synchronized
    fun contenu(): ContenuRepas {
        if (!fichier.exists()) return ContenuRepas()
        return lire(fichier.readText(Charsets.UTF_8))
    }

    fun reglages(): ReglagesTirage = contenu().reglages

    /** Date de dernière écriture du fichier (0 s'il n'existe pas) : sert de clé au cache du Labo. */
    fun derniereModification(): Long = if (fichier.exists()) fichier.lastModified() else 0L

    fun phrase(id: String): PhraseRepas? = contenu().phrases.firstOrNull { it.id == id }

    fun phrasesDuJour(jour: LocalDate): List<PhraseRepas> =
        contenu().phrases.filter { it.jour == jour }.sortedWith(compareBy({ it.moment.ordinal }, { it.horodatage }))

    fun tirage(jour: LocalDate, moment: Moment): TirageMoment? =
        contenu().tirages.firstOrNull { it.jour == jour && it.moment == moment }

    /** Premier jour où un moment a été soumis au tirage (départ du compte de 4 semaines avant le premier recalcul). */
    fun premierTirage(): LocalDate? = contenu().tirages.minOfOrNull { it.jour }

    /** Extraction qui fait foi pour une phrase : la plus récente. Null = pas encore lue. */
    fun extractionRetenue(phraseId: String): Extraction? =
        contenu().extractions.filter { it.phraseId == phraseId }.maxByOrNull { it.horodatage }

    /**
     * Lecture à reprendre pour [phrase] (27/11) : l'extraction retenue d'**une autre** phrase dont le texte normalisé
     * (`Texte.phrase`) est identique, à condition qu'elle vienne du prompt [versionPrompt] en vigueur. Même phrase, même
     * lecture, sans nouvel appel au LLM : deux lectures du même petit-déj ne devinent plus deux fois les grammes. S'il y
     * en a plusieurs, la plus ancienne ; null si aucune. Le moment de la phrase n'entre pas dans la comparaison.
     */
    fun extractionIdentique(phrase: PhraseRepas, versionPrompt: Int): Extraction? {
        val cible = Texte.phrase(phrase.texte)
        if (cible.isEmpty()) return null
        val c = contenu()
        val jumelles = c.phrases.filter { it.id != phrase.id && Texte.phrase(it.texte) == cible }.map { it.id }.toSet()
        if (jumelles.isEmpty()) return null
        return c.extractions.groupBy { it.phraseId }
            .filterKeys { it in jumelles }
            .map { (_, l) -> l.maxBy { it.horodatage } }
            .filter { it.versionPrompt == versionPrompt }
            .minWithOrNull(compareBy({ it.horodatage }, { it.phraseId }))
    }

    /**
     * Phrases à (re)lire à l'ouverture suivante : sans aucune extraction (hors ligne, chaîne en échec, appli fermée) et,
     * si [versionPrompt] est donnée, celles dont l'extraction retenue vient d'une autre version du prompt (26/11 : le
     * prompt corrigé doit s'appliquer aussi aux phrases déjà lues). L'ancienne lecture reste affichée jusqu'à la nouvelle.
     */
    fun phrasesEnAttente(versionPrompt: Int? = null): List<PhraseRepas> {
        val c = contenu()
        val retenues = c.extractions.groupBy { it.phraseId }.mapValues { (_, l) -> l.maxBy { it.horodatage } }
        return c.phrases.filter { p ->
            val e = retenues[p.id]
            e == null || (versionPrompt != null && e.versionPrompt != versionPrompt)
        }.sortedWith(compareBy({ it.jour }, { it.moment.ordinal }, { it.horodatage }))
    }

    /** Table des π en vigueur (valeurs de départ si jamais recalculée). */
    fun probas(): ProbasTirage = ProbasTirage(reglages().probas ?: emptyMap())

    // ---------- Écriture ----------

    @Synchronized
    fun ajouterPhrase(p: PhraseRepas) {
        val c = contenu()
        ecrire(c.copy(phrases = c.phrases.filter { it.id != p.id } + p))
    }

    /** Retire une phrase et ses extractions (correction d'une phrase : on supprime puis on recrée, nouvelle id). Faux si inconnue. */
    @Synchronized
    fun supprimerPhrase(id: String): Boolean {
        val c = contenu()
        if (c.phrases.none { it.id == id }) return false
        ecrire(c.copy(phrases = c.phrases.filter { it.id != id }, extractions = c.extractions.filter { it.phraseId != id }))
        return true
    }

    /** Le tap petite / normale / grosse d'une phrase (null l'efface). Faux si la phrase est inconnue. */
    @Synchronized
    fun definirQuantite(id: String, quantite: Quantite?): Boolean {
        val c = contenu()
        if (c.phrases.none { it.id == id }) return false
        ecrire(c.copy(phrases = c.phrases.map { if (it.id == id) it.copy(quantite = quantite) else it }))
        return true
    }

    /**
     * Relecture après coup d'un aliment (v1.20) : [delta] −1, 0 (retire la correction) ou +1. L'extraction brute n'est pas
     * touchée. Faux si la phrase est inconnue.
     */
    @Synchronized
    fun definirCorrection(id: String, nomAliment: String, delta: Int): Boolean {
        val c = contenu()
        if (c.phrases.none { it.id == id }) return false
        val cle = Corrections.cle(nomAliment)
        if (cle.isEmpty()) return false
        ecrire(c.copy(phrases = c.phrases.map { p ->
            if (p.id != id) p else p.copy(corrections = if (delta == 0) p.corrections - cle else p.corrections + (cle to delta.coerceIn(-1, 1)))
        }))
        return true
    }

    /** Lot 5 A : note la réponse de Damien à une proposition de facteur. Remplace celle du même jour et de la même classe. */
    @Synchronized
    fun enregistrerDecision(d: DecisionFacteur) {
        val c = contenu()
        ecrire(c.copy(decisions = (c.decisions.filter { !(it.quantite == d.quantite && it.jour == d.jour) } + d).sortedBy { it.jour }))
    }

    @Synchronized
    fun enregistrerTirage(t: TirageMoment) {
        val c = contenu()
        ecrire(c.copy(tirages = c.tirages.filter { !(it.jour == t.jour && it.moment == t.moment) } + t))
    }

    @Synchronized
    fun enregistrerExtraction(e: Extraction) {
        val c = contenu()
        ecrire(c.copy(extractions = c.extractions.filter { cle(it) != cle(e) } + e))
    }

    /** Graine fixe du tirage : créée au premier appel avec [generer], puis toujours la même (et sauvegardée). */
    @Synchronized
    fun graine(generer: () -> Long = { SecureRandom().nextLong() }): Long {
        val c = contenu()
        c.reglages.graine?.let { return it }
        val g = generer()
        ecrire(c.copy(reglages = c.reglages.copy(graine = g)))
        return g
    }

    /** Nouvelle table de π après un recalcul de Neyman effectué le [recalculLe]. */
    @Synchronized
    fun enregistrerProbas(probas: ProbasTirage, recalculLe: LocalDate) {
        val c = contenu()
        ecrire(c.copy(reglages = c.reglages.copy(probas = probas.table(), dernierRecalcul = recalculLe)))
    }

    // ---------- Sauvegarde ----------

    fun exportJson(): String = texte(contenu())

    /**
     * Fusionne une sauvegarde : pour une même clé, la sauvegarde l'emporte ; ses réglages aussi. Renvoie le nombre de
     * phrases importées. Un texte illisible ou d'une version inconnue lève une exception **avant** toute écriture.
     */
    @Synchronized
    fun importJson(texte: String): Int {
        val importe = lire(texte)
        val actuel = contenu()
        val fusion = ContenuRepas(
            reglages = ReglagesTirage(
                graine = importe.reglages.graine ?: actuel.reglages.graine,
                probas = importe.reglages.probas ?: actuel.reglages.probas,
                dernierRecalcul = importe.reglages.dernierRecalcul ?: actuel.reglages.dernierRecalcul,
            ),
            phrases = (actuel.phrases.associateBy { it.id } + importe.phrases.associateBy { it.id }).values.toList(),
            tirages = (actuel.tirages.associateBy { it.jour to it.moment } + importe.tirages.associateBy { it.jour to it.moment }).values.toList(),
            extractions = (actuel.extractions.associateBy { cle(it) } + importe.extractions.associateBy { cle(it) }).values.toList(),
            decisions = (actuel.decisions.associateBy { it.quantite to it.jour } + importe.decisions.associateBy { it.quantite to it.jour }).values.sortedBy { it.jour },
        )
        ecrire(fusion)
        return importe.phrases.size
    }

    // ---------- Fichier ----------

    private fun cle(e: Extraction) = Triple(e.phraseId, e.versionPrompt, e.versionCiqual)

    private fun ecrire(c: ContenuRepas) {
        val dossier = fichier.absoluteFile.parentFile
        dossier?.mkdirs()
        val tmp = File(dossier, fichier.name + ".tmp")
        FileOutputStream(tmp).use {
            it.write(texte(c).toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        try {
            Files.move(tmp.toPath(), fichier.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), fichier.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    // ---------- Format JSON ----------

    private companion object {
        const val VERSION = 1
        val joli = Json { prettyPrint = true }

        fun texte(c: ContenuRepas): String = joli.encodeToString(JsonObject.serializer(), versJson(c)) + "\n"

        fun lire(texte: String): ContenuRepas {
            try {
                val racine = Json.parseToJsonElement(texte).jsonObject
                // Un lecteur par version ; l'écriture se fait toujours dans la dernière. Absent = 1.
                return when (val version = racine["version"]?.jsonPrimitive?.intOrNull ?: 1) {
                    1 -> lireV1(racine)
                    else -> throw VersionInconnue(version)
                }
            } catch (e: VersionInconnue) {
                throw e
            } catch (e: Exception) {
                throw FormatIllisible(e)
            }
        }

        fun versJson(c: ContenuRepas): JsonObject = buildJsonObject {
            put("version", VERSION)
            putJsonObject("reglages") {
                c.reglages.graine?.let { put("graine", it) }
                c.reglages.probas?.let { table ->
                    putJsonObject("probas") { table.entries.sortedBy { it.key.code }.forEach { (s, p) -> put(s.code, p) } }
                }
                c.reglages.dernierRecalcul?.let { put("dernier_recalcul", it.toString()) }
            }
            // Lot 5 A : absent = aucune réponse (fichiers d'avant inchangés, octet pour octet).
            if (c.decisions.isNotEmpty()) putJsonArray("facteurs") {
                c.decisions.sortedWith(compareBy({ it.jour }, { it.quantite.ordinal })).forEach { d ->
                    add(buildJsonObject {
                        put("quantite", d.quantite.code)
                        put("valeur", d.valeur)
                        put("jour", d.jour.toString())
                        put("adopte", d.adopte)
                    })
                }
            }
            putJsonArray("phrases") {
                c.phrases.sortedWith(compareBy({ it.jour }, { it.moment.ordinal }, { it.horodatage }, { it.id })).forEach { p ->
                    add(buildJsonObject {
                        put("id", p.id)
                        put("jour", p.jour.toString())
                        put("moment", p.moment.code)
                        put("texte", p.texte)
                        put("origine", p.origine.code)
                        put("tardive", p.tardive)
                        put("horodatage", p.horodatage.toString())
                        p.quantite?.let { put("quantite", it.code) } // absent = pas de tap (fichiers d'avant l'étape 6 inchangés)
                        // v1.20 : absent = aucune correction (fichiers d'avant inchangés, octet pour octet).
                        if (p.corrections.isNotEmpty()) putJsonObject("corrections") {
                            p.corrections.entries.sortedBy { it.key }.forEach { (nom, d) -> put(nom, d) }
                        }
                    })
                }
            }
            putJsonArray("tirages") {
                c.tirages.sortedWith(compareBy({ it.jour }, { it.moment.ordinal })).forEach { t ->
                    add(buildJsonObject {
                        put("jour", t.jour.toString())
                        put("moment", t.moment.code)
                        put("strate", t.strate.code)
                        put("pi", t.pi)
                        put("graine", t.graine)
                        put("reponse", t.reponse?.code)
                        put("tardive", t.tardive)
                    })
                }
            }
            putJsonArray("extractions") {
                c.extractions.sortedWith(compareBy({ it.horodatage }, { it.phraseId }, { it.versionPrompt }, { it.versionCiqual })).forEach { e ->
                    add(buildJsonObject {
                        put("phrase_id", e.phraseId)
                        put("json_brut", e.jsonBrut)
                        put("modele", e.modele)
                        put("version_prompt", e.versionPrompt)
                        put("version_ciqual", e.versionCiqual)
                        putJsonArray("erreurs") { e.erreurs.forEach { add(JsonPrimitive(it)) } }
                        putJsonArray("bascules") { e.bascules.forEach { add(JsonPrimitive(it)) } }
                        put("horodatage", e.horodatage.toString())
                        if (e.decompositions.isNotEmpty()) {
                            putJsonArray("decompositions") {
                                e.decompositions.forEach { d ->
                                    add(buildJsonObject {
                                        put("nom", d.nom)
                                        put("grammes", d.grammes)
                                        put("json_brut", d.jsonBrut)
                                    })
                                }
                            }
                        }
                    })
                }
            }
        }

        fun lireV1(o: JsonObject): ContenuRepas {
            val r = o["reglages"]?.jsonObject
            val reglages = ReglagesTirage(
                graine = r?.get("graine")?.takeIf { it !is JsonNull }?.jsonPrimitive?.long,
                probas = r?.get("probas")?.takeIf { it !is JsonNull }?.jsonObject
                    ?.entries?.associate { (code, v) -> Strate.depuisCode(code) to v.jsonPrimitive.double },
                dernierRecalcul = r?.get("dernier_recalcul")?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let(LocalDate::parse),
            )
            fun JsonObject.texte(cle: String) = getValue(cle).jsonPrimitive.content
            val phrases = (o["phrases"]?.jsonArray ?: emptyList()).map { it.jsonObject }.map { p ->
                PhraseRepas(
                    id = p.texte("id"),
                    jour = LocalDate.parse(p.texte("jour")),
                    moment = Moment.depuisCode(p.texte("moment")),
                    texte = p.texte("texte"),
                    origine = Origine.depuisCode(p.texte("origine")),
                    tardive = p.getValue("tardive").jsonPrimitive.boolean,
                    horodatage = Instant.parse(p.texte("horodatage")),
                    quantite = p["quantite"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let(Quantite::depuisCode),
                    corrections = p["corrections"]?.takeIf { it !is JsonNull }?.jsonObject
                        ?.mapValues { (_, v) -> v.jsonPrimitive.int.coerceIn(-1, 1) }
                        ?.filterValues { it != 0 }.orEmpty(),
                )
            }
            val tirages = (o["tirages"]?.jsonArray ?: emptyList()).map { it.jsonObject }.map { t ->
                val moment = Moment.depuisCode(t.texte("moment"))
                TirageMoment(
                    jour = LocalDate.parse(t.texte("jour")),
                    moment = moment,
                    strate = Strate.depuisCode(t.texte("strate")),
                    pi = t.getValue("pi").jsonPrimitive.double,
                    graine = t.getValue("graine").jsonPrimitive.long,
                    reponse = t["reponse"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content?.let(Reponse::depuisCode),
                    tardive = t.getValue("tardive").jsonPrimitive.boolean,
                )
            }
            val extractions = (o["extractions"]?.jsonArray ?: emptyList()).map { it.jsonObject }.map { e ->
                Extraction(
                    phraseId = e.texte("phrase_id"),
                    jsonBrut = e.texte("json_brut"),
                    modele = e.texte("modele"),
                    versionPrompt = e.getValue("version_prompt").jsonPrimitive.int,
                    versionCiqual = e.texte("version_ciqual"),
                    erreurs = e.getValue("erreurs").jsonArray.map { it.jsonPrimitive.content },
                    bascules = e.getValue("bascules").jsonArray.map { it.jsonPrimitive.content },
                    horodatage = Instant.parse(e.texte("horodatage")),
                    decompositions = (e["decompositions"]?.jsonArray ?: emptyList()).map { it.jsonObject }.map { d ->
                        DecompositionBrute(
                            nom = d.texte("nom"),
                            grammes = d.getValue("grammes").jsonPrimitive.double,
                            jsonBrut = d.texte("json_brut"),
                        )
                    },
                )
            }
            val decisions = (o["facteurs"]?.jsonArray ?: emptyList()).map { it.jsonObject }.map { d ->
                DecisionFacteur(
                    quantite = Quantite.depuisCode(d.texte("quantite")),
                    valeur = d.getValue("valeur").jsonPrimitive.double,
                    jour = LocalDate.parse(d.texte("jour")),
                    adopte = d.getValue("adopte").jsonPrimitive.boolean,
                )
            }
            return ContenuRepas(reglages, phrases, tirages, extractions, decisions)
        }
    }
}
