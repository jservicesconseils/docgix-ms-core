package ca.docgix.core.reading;

import com.google.i18n.phonenumbers.PhoneNumberMatch;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.Leniency;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Retrouve dans le texte d'une lettre, d'un contrat ou d'une facture ce que le guichet doit saisir. Ne propose
 * rien quand il hésite : un champ vide se remplit, un champ faux passe inaperçu.
 */
public final class LetterParser {

    /** Un choix d'une liste de l'organisation. */
    public record Option(UUID id, String name) {
    }

    /** Ce que l'on sait de l'organisation qui reçoit. {@code countryCode} sert à lire un numéro sans indicatif. */
    public record Context(String organization, String countryCode, List<Option> requestTypes,
                          List<Option> departments) {
    }

    private static final int MAX_LENGTH = 200;
    private static final int HEADER_LINES = 8;
    private static final int TITLE_LINES = 15;

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern SUBJECT = Pattern.compile("^(?:objet|subject|concerne)\\s*[:;.\\-–—]+\\s*(\\S.*)", FLAGS);
    /** Sans « Objet : », le titre du document en tient lieu : « CONTRAT DE BAIL », « Facture n° 118 ». */
    private static final Pattern TITLE = Pattern.compile("^(?:contrat|convention|avenant|facture|attestation|certificat"
            + "|proc[èe]s[- ]verbal|rapport|bon de commande|devis|contract|agreement|invoice|report|purchase order)\\b.*", FLAGS);
    private static final Pattern NAME = Pattern.compile(
            "^(?:nom(?: et pr[ée]noms?| complet)?|pr[ée]noms? et nom|exp[ée]diteur|(?:full )?name|from)\\s*[:;]\\s*(\\S.*)", FLAGS);
    private static final Pattern FIRST_NAME = Pattern.compile("^pr[ée]noms?\\s*[:;]\\s*(\\S.*)", FLAGS);
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+");
    private static final Pattern ITEMS = Pattern.compile(
            "(?:pi[èe]ces?\\s+jointes?|\\bp\\.?\\s?j\\b\\.?|enclosures?|attachments?)(.*)", FLAGS);
    private static final Pattern COUNT = Pattern.compile("^\\W*(\\d{1,3})\\b(?!\\s?[.)]\\s*\\p{L})");
    private static final Pattern BULLET = Pattern.compile("^(?:[-–—•*·«»e]|\\d{1,2}\\s?[.)\\-])\\s+\\S.*");
    private static final Pattern CIVILITY = Pattern.compile("^(?:M\\.|Mr\\.?|Mme|Mlle|Monsieur|Madame|Mademoiselle|Dr\\.?)\\s+(?=\\S)");
    private static final Pattern CLOSING = Pattern.compile(
            "salutations|cordialement|consid[ée]ration|sentiments|sincerely|regards|faithfully", FLAGS);
    /** Là où commence la lettre elle-même, ou le destinataire. */
    private static final Pattern BODY = Pattern.compile("^(?:objet|subject|concerne|monsieur|madame|dear|[àa]\\b.*|to\\b.*)", FLAGS);
    /** Une ligne qui a la forme d'un nom sans en être un, sans accents ni majuscules. */
    private static final Pattern NOT_A_NAME = Pattern.compile("\\b(?:republique|travail|liberte|patrie|ministere|quartier|rue"
            + "|avenue|boulevard|bp|tel|telephone|cel|email|courriel|adresse|demande|lettre|facture|curriculum|objet"
            + "|contrat|convention|avenant|entre|le|signature|fait|attention|reclamation|invoice|letter|phone|address)\\b");
    private static final Pattern PARTICLE = Pattern.compile("de|du|des|la|les|l|d|et|à|a|au|aux|of|the|and|&");

    /** Mots qui trahissent un type de demande, quel que soit le nom que l'organisation lui a donné. */
    private static final List<List<String>> FAMILIES = List.of(
            List.of("contrat", "convention", "avenant", "contract", "agreement"),
            List.of("factur", "invoice", "net a payer", "montant total", "total ttc"),
            List.of("reclamation", "plainte", "complaint", "nuisance", "mecontentement"),
            List.of("candidature", "emploi", "stage", "recrutement", "curriculum", "job application"),
            List.of("autorisation", "permis", "permit", "autoriser"),
            List.of("document", "copie", "attestation", "certificat", "extrait", "acte de", "duplicata"));
    /** Mots présents dans trop de noms de types pour les départager. */
    private static final List<String> VAGUE = List.of("demande", "autre", "courrier", "request", "other", "mail", "lettre", "signer", "sign");

    private LetterParser() {
    }

    public static Suggestion parse(String text, Context context) {
        // Une ligne vide sépare l'objet de la formule d'appel, dont la majuscule se lit parfois mal.
        String subject = subject(text.lines().map(String::strip).toList());
        List<String> lines = text.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
        if (lines.isEmpty()) {
            return Suggestion.NONE;
        }
        String folded = fold(text);
        Suggestion read = new Suggestion(true, subject, depositor(lines, context.organization()),
                phone(text, context.countryCode()), email(text), items(lines),
                best(context.requestTypes(), type -> typeScore(type, fold(subject == null ? "" : subject), folded)),
                best(context.departments(), department -> departmentScore(department, lines)));
        return read.equals(new Suggestion(true, null, null, null, null, null, null, null)) ? Suggestion.NONE : read;
    }

    private static String subject(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            Matcher matcher = SUBJECT.matcher(lines.get(i));
            if (matcher.find()) {
                String subject = matcher.group(1);
                // Un objet sur deux lignes : la suite commence par une minuscule.
                if (i + 1 < lines.size() && !lines.get(i + 1).isEmpty()
                        && Character.isLowerCase(lines.get(i + 1).codePointAt(0))) {
                    subject += " " + lines.get(i + 1);
                }
                return shorten(subject.replaceFirst("[\\s.,;]+$", ""));
            }
        }
        return lines.stream().limit(TITLE_LINES).filter(line -> TITLE.matcher(line).matches())
                .findFirst().map(LetterParser::withoutCapitals).map(LetterParser::shorten).orElse(null);
    }

    /** « CONTRAT DE BAIL » devient « Contrat de bail ». */
    private static String withoutCapitals(String title) {
        return title.equals(title.toUpperCase(Locale.ROOT))
                ? title.charAt(0) + title.substring(1).toLowerCase(Locale.ROOT) : title;
    }

    /** Un champ « Nom : », puis l'en-tête, puis la signature. */
    private static String depositor(List<String> lines, String organization) {
        for (int i = 0; i < lines.size(); i++) {
            Matcher name = NAME.matcher(lines.get(i));
            if (name.find()) {
                Matcher first = FIRST_NAME.matcher(i + 1 < lines.size() ? lines.get(i + 1) : "");
                return shorten(first.find() ? first.group(1) + " " + name.group(1) : name.group(1));
            }
        }
        for (String line : lines.subList(0, Math.min(HEADER_LINES, lines.size()))) {
            if (BODY.matcher(line).find() || fold(line).contains(fold(organization))) {
                break;
            }
            if (looksLikeAName(line)) {
                return shorten(line);
            }
        }
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (CLOSING.matcher(lines.get(i)).find()) {
                return lines.subList(i + 1, lines.size()).stream()
                        .map(line -> CIVILITY.matcher(line).replaceFirst(""))
                        .filter(LetterParser::looksLikeAName).findFirst().map(LetterParser::shorten).orElse(null);
            }
        }
        return null;
    }

    private static boolean looksLikeAName(String line) {
        String[] words = line.split("[\\s’']+");
        if (words.length < 2 || words.length > 7 || !line.matches("[\\p{L}\\s’'.&\\-]+")
                || NOT_A_NAME.matcher(fold(line)).find()) {
            return false;
        }
        for (String word : words) {
            if (!Character.isUpperCase(word.codePointAt(0)) && !PARTICLE.matcher(word).matches()) {
                return false;
            }
        }
        return true;
    }

    private static String phone(String text, String countryCode) {
        PhoneNumberUtil phones = PhoneNumberUtil.getInstance();
        for (PhoneNumberMatch match : phones.findNumbers(text, countryCode, Leniency.VALID, 50)) {
            return phones.format(match.number(), PhoneNumberFormat.E164);
        }
        return null;
    }

    private static String email(String text) {
        Matcher matcher = EMAIL.matcher(text);
        return matcher.find() ? matcher.group().toLowerCase(Locale.ROOT) : null;
    }

    /** Le nombre écrit après « Pièces jointes », ou le nombre de lignes de la liste qui suit. */
    private static Integer items(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            Matcher matcher = ITEMS.matcher(lines.get(i));
            if (!matcher.find()) {
                continue;
            }
            Matcher count = COUNT.matcher(matcher.group(1));
            if (count.find()) {
                int items = Integer.parseInt(count.group(1));
                return items > 0 ? items : null;
            }
            int bullets = 0;
            while (i + 1 + bullets < lines.size() && BULLET.matcher(lines.get(i + 1 + bullets)).matches()) {
                bullets++;
            }
            if (bullets > 0) {
                return bullets;
            }
        }
        return null;
    }

    private static int typeScore(Option type, String subject, String text) {
        String name = fold(type.name());
        if (name.startsWith("autre") || name.startsWith("other")) {
            return 0;
        }
        int score = 0;
        for (String word : name.split("[^\\p{L}]+")) {
            if (word.length() > 3 && !VAGUE.contains(word)) {
                score += weight(word.substring(0, Math.max(4, word.length() - 2)), subject, text);
            }
        }
        for (List<String> family : FAMILIES) {
            if (family.stream().anyMatch(name::contains)) {
                for (String word : family) {
                    score += weight(word, subject, text);
                }
            }
        }
        return score;
    }

    /** L'objet compte plus que le corps, où un mot peut passer par hasard. */
    private static int weight(String start, String subject, String text) {
        return startsAWord(subject, start) ? 5 : startsAWord(text, start) ? 1 : 0;
    }

    /** Le nom du service, sur une ligne qui s'adresse à lui. Ailleurs, « la direction » ou « finances » ne dit rien. */
    private static int departmentScore(Option department, List<String> lines) {
        Pattern addressed = Pattern.compile("(?:\\bservices?\\b|\\bdirection\\b|\\bdepartement\\b|\\bdepartment\\b"
                + "|\\battention\\b|\\bchef\\b|\\bresponsable\\b|^a la |^au )");
        String name = fold(department.name()).replaceFirst("^(?:service|direction)\\s+(?:de la |de l'|des |du |de |d')?", "");
        return (int) lines.stream().map(LetterParser::fold)
                .filter(line -> addressed.matcher(line).find() && line.length() < 90 && isAWord(line, name)).count();
    }

    /** Le meilleur choix, ou rien en cas d'égalité. */
    private static UUID best(List<Option> options, ToIntFunction<Option> score) {
        Option best = null;
        int highest = 0;
        for (Option option : options) {
            int value = score.applyAsInt(option);
            if (value > highest) {
                highest = value;
                best = option;
            } else if (value == highest) {
                best = null;
            }
        }
        return best == null ? null : best.id();
    }

    private static boolean startsAWord(String text, String start) {
        return Pattern.compile("(?<!\\p{L})" + Pattern.quote(start)).matcher(text).find();
    }

    private static boolean isAWord(String text, String word) {
        return Pattern.compile("(?<!\\p{L})" + Pattern.quote(word) + "(?!\\p{L})").matcher(text).find();
    }

    private static String shorten(String text) {
        String clean = text.strip().replaceAll("\\s+", " ");
        return clean.length() > MAX_LENGTH ? clean.substring(0, MAX_LENGTH).strip() : clean;
    }

    /** Sans accents ni majuscules : la reconnaissance de texte perd souvent les accents. */
    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('’', '\'')
                .toLowerCase(Locale.ROOT);
    }
}
