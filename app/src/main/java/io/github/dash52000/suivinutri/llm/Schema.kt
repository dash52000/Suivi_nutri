package io.github.dash52000.suivinutri.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Schéma de sortie unique de la lecture d'une phrase du repas (lot v1.18 B, fiche SPEC section 7), et prompt.
 *
 * Format strict de Groq, accepté aussi par Gemini : toutes les propriétés dans `required`,
 * `additionalProperties: false`, une valeur facultative est une union avec `null`.
 * Le `moment` d'un aliment est un `anyOf` (chaîne de l'énumération ou null) plutôt qu'un `enum` contenant `null` :
 * la doc Gemini ne garantit pas `null` dans un `enum` (vérifié le 26/11/2026), `anyOf` passe chez les deux.
 *
 * Le LLM ne produit que des données : ni kcal, ni nutriments, ni texte affiché (garde-fou 6.4).
 * Toute modification du prompt ou du schéma doit incrémenter [VERSION_PROMPT] (stockée avec chaque extraction).
 */
object Schema {

    /**
     * 1 : premier prompt · 2 (26/11) : support et garniture en lignes distinctes, noms sans marque, whey ·
     * 3 (27/11) : table des portions types en grammes, `portion_source` « unites » (nombre sans poids, marge 25 %),
     * « explicite » réservé au poids ou au volume dit ·
     * 4 (30/11) : une part, une tranche ou un morceau d'un plat rond est une fraction du plat (1/8), jamais le plat entier ;
     * « pizza surgelée » se nomme « pizza ». La décomposition d'un plat sans ligne CIQUAL est une deuxième passe à part
     * ([PROMPT_DECOMPOSITION]), pas une règle de ce prompt.
     */
    const val VERSION_PROMPT = 4

    val PORTIONS = listOf("explicite", "unites", "standard", "grosse", "petite")
    val MOMENTS_ALIMENT = listOf("matin", "midi", "apres-midi", "soir", "nuit")
    val CONFIANCES = listOf("haute", "moyenne", "basse")

    /** Moments de saisie (les quatre champs de Ce soir), envoyés avec la phrase. */
    val MOMENTS_SAISIE = listOf("matin", "midi", "soir", "grignotage")

    /** Phrase fixe du bouton « Tester les modèles » : jamais une vraie phrase de Damien. */
    const val PHRASE_TEST = "omelette 3 œufs, salade, pain"
    const val MOMENT_TEST = "soir"

    val SCHEMA: JsonObject = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        putJsonArray("required") { listOf("aliments", "boissons", "tags", "confiance").forEach { add(JsonPrimitive(it)) } }
        putJsonObject("properties") {
            putJsonObject("aliments") {
                put("type", "array")
                putJsonObject("items") {
                    put("type", "object")
                    put("additionalProperties", false)
                    putJsonArray("required") {
                        listOf("nom", "grammes", "portion_source", "moment", "rab").forEach { add(JsonPrimitive(it)) }
                    }
                    putJsonObject("properties") {
                        putJsonObject("nom") { put("type", "string") }
                        putJsonObject("grammes") { put("type", "number") }
                        putJsonObject("portion_source") {
                            put("type", "string")
                            put("enum", chaines(PORTIONS))
                        }
                        putJsonObject("moment") {
                            putJsonArray("anyOf") {
                                add(buildJsonObject {
                                    put("type", "string")
                                    put("enum", chaines(MOMENTS_ALIMENT))
                                })
                                add(buildJsonObject { put("type", "null") })
                            }
                        }
                        putJsonObject("rab") { put("type", "boolean") }
                    }
                }
            }
            putJsonObject("boissons") {
                put("type", "array")
                putJsonObject("items") {
                    put("type", "object")
                    put("additionalProperties", false)
                    putJsonArray("required") { listOf("nom", "format", "degre").forEach { add(JsonPrimitive(it)) } }
                    putJsonObject("properties") {
                        putJsonObject("nom") { put("type", "string") }
                        putJsonObject("format") { put("type", nullable("string")) }
                        putJsonObject("degre") { put("type", nullable("number")) }
                    }
                }
            }
            putJsonObject("tags") {
                put("type", "object")
                put("additionalProperties", false)
                putJsonArray("required") { listOf("lieu", "rab", "dessert", "alcool").forEach { add(JsonPrimitive(it)) } }
                putJsonObject("properties") {
                    putJsonObject("lieu") { put("type", nullable("string")) }
                    putJsonObject("rab") { put("type", nullable("boolean")) }
                    putJsonObject("dessert") { put("type", nullable("boolean")) }
                    putJsonObject("alcool") { put("type", nullable("boolean")) }
                }
            }
            putJsonObject("confiance") {
                put("type", "string")
                put("enum", chaines(CONFIANCES))
            }
        }
    }

    val PROMPT: String = """
        Tu lis une phrase courte, souvent dictée, qui décrit ce qu'une personne a mangé et bu à un moment de la journée.
        Tu réponds uniquement par un objet JSON conforme au schéma fourni. Aucun texte autour.

        Règles :
        - aliments : chaque aliment solide ou plat, avec un nom générique en français (« omelette », « pain », « lasagnes »).
          N'y mets pas les boissons.
        - Sépare toujours le support de ce qu'on met dessus ou dedans, en lignes distinctes : « tartine de beurre de
          cacahuète et confiture » donne pain + beurre de cacahuète + confiture ; « tartine de St Moret » donne pain +
          fromage frais à tartiner ; « sandwich jambon beurre » donne pain + jambon + beurre. Une garniture sans quantité
          dite prend la portion de la table ci-dessous (de l'ordre de 10 à 30 g hors table), pas celle d'un plat.
        - Nom sans marque pour un aliment : « St Moret » donne « fromage frais à tartiner », « Nutella » donne « pâte à
          tartiner chocolat noisette ». Une poudre de protéine (whey, isolate) s'appelle « whey ».
        - grammes : la quantité mangée, en grammes. Si la phrase donne un poids, prends-le. Sinon, pour un aliment de la
          table des portions types, prends le poids de la table (multiplié par le nombre d'unités dit) au lieu de le
          deviner ; hors table, estime une portion ordinaire. Tu ne calcules jamais de calories ni de nutriments.
        - Parts : « une part », « une tranche » ou « un morceau » d'un plat rond (pizza, tarte, quiche, gâteau) est une
          fraction du plat, jamais le plat entier. Une part vaut 1/8 du plat : estime le poids d'un plat entier usuel de
          ce type, puis divise par 8 (« 2 parts » = 2/8, « un quart » = 2/8, « la moitié » = 4/8 ; « une pizza » ou « une
          tarte » sans précision = le plat entier). Une seule ligne par plat : le nom reste celui du plat (« tarte aux
          pommes », « quiche lorraine », « pizza jambon fromage », « pizza maison ») et les grammes sont ceux de ce qui est
          mangé. Pour une pizza surgelée ou du commerce, le nom est « pizza » (plus la garniture si elle est dite).
        - portion_source :
          « explicite » seulement si la phrase donne un poids ou un volume (« 200 g », « 33 cl », « 2 cuillères à soupe ») ;
          « unites » si elle donne un nombre d'unités ou de pièces sans poids ni volume (« 1 tartine », « 2 crépinettes »,
          « 1 steak haché », « 3 œufs », « 2 tranches », « 2 parts ») : les grammes sont alors ceux de la table, ou ton
          estimation ;
          « grosse » ou « petite » si la phrase qualifie la portion (« grosse assiette », « un peu de », « petite part ») ;
          « standard » sinon, et pour les mots vagues (« des », « quelques »), et pour une garniture sans quantité.
        - moment : seulement si la phrase précise l'heure ou le moment de cet aliment (« 16h » donne « apres-midi ») ; sinon null.
        - rab : true seulement pour la part resservie (« + ½ en rab », « resservi ») ; sinon false.
        - boissons : nom, format (« 33 cl », « verre », « bouteille ») et degré d'alcool s'ils sont dits ou évidents, sinon null.
        - tags : lieu (« maison », « beaux-parents », « boulot », « restaurant »…) si la phrase le dit, sinon null ;
          rab, dessert, alcool : true si la phrase le dit, false seulement si elle dit explicitement le contraire
          (« pas de dessert »), null sinon.
        - confiance : « haute » si la phrase est précise, « moyenne » si une partie est floue, « basse » si elle est vague.
        - N'invente rien : une information absente reste null.

        Table des portions types : poids en grammes de ce qu'on mange (sans coquille ni peau), jamais des calories.
        - tartine (une tranche de pain ou de baguette) : 35
        - beurre, pâte à tartiner, beurre de cacahuète (sur une tartine) : 15
        - confiture, miel (sur une tartine) : 20
        - fromage frais à tartiner : 20
        - fromage (une part ou une tranche) : 30
        - tranche de jambon : 40
        - œuf : 50
        - yaourt : 125
        - fruit moyen (pomme, poire, orange, banane) : 130
    """.trimIndent()

    /**
     * Deuxième passe (v4, 30/11) : un aliment que CIQUAL ne reconnaît pas (« pizza maison ») est décomposé en ingrédients
     * usuels, qui repassent chacun par CIQUAL. Même schéma de sortie que la lecture d'une phrase (aliments = ingrédients),
     * donc même validation ; une seule demande par aliment, sans lien avec le reste de la phrase.
     */
    val PROMPT_DECOMPOSITION: String = """
        Tu décomposes un plat en ses ingrédients. On te donne le nom d'un plat et le poids mangé, en grammes.
        Tu réponds uniquement par un objet JSON conforme au schéma fourni. Aucun texte autour.

        Règles :
        - aliments : les ingrédients usuels du plat, de 1 à 8 lignes, un ingrédient par ligne, avec un nom générique en
          français tel qu'on le trouve dans une table de composition des aliments (« pâte à pizza », « sauce tomate »,
          « mozzarella », « jambon blanc », « œuf », « crème fraîche », « oignon »). Pas de marque, pas de plat composé
          dans la liste (décompose-le encore), pas de boisson. Si le plat est déjà un seul ingrédient (« courgette »),
          une seule ligne avec ce nom.
        - grammes : le poids de chaque ingrédient dans la quantité mangée ; leur somme est égale au poids donné. Tu ne
          calcules jamais de calories ni de nutriments.
        - portion_source : « standard » pour toutes les lignes. moment : null. rab : false.
        - boissons : liste vide. tags : lieu, rab, dessert et alcool à null. confiance : « moyenne ».
        - Si le plat est peu connu, donne la composition la plus courante ; n'invente pas d'ingrédient exotique.
    """.trimIndent()

    /** Message utilisateur : le texte de la phrase et son moment, rien d'autre (fiche SPEC section 7). */
    fun message(texte: String, moment: String): String = "Moment : $moment\nPhrase : ${texte.trim()}"

    /** Message de la deuxième passe : le nom du plat et son poids, rien d'autre (jamais la phrase d'origine). */
    fun messageDecomposition(nom: String, grammes: Double): String =
        "Plat : ${nom.trim()}\nPoids mangé : ${Math.round(grammes)} g"

    private fun chaines(valeurs: List<String>): JsonArray = buildJsonArray { valeurs.forEach { add(JsonPrimitive(it)) } }

    private fun nullable(type: String): JsonArray = buildJsonArray {
        add(JsonPrimitive(type))
        add(JsonPrimitive("null"))
    }
}
