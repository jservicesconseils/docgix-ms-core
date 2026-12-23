package ca.docgix.core.reading;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public class LetterParserTest {

    public static final String LETTER = """
            Afi Mensah
            Quartier Kpota, Novikopé
            Tél. : 90 12 34 56
            Courriel : afi.mensah@exemple.tg

            À Monsieur le Maire
            Mairie de Novikopé
            À l'attention du service Urbanisme

            Novikopé, le 21 décembre 2026

            Objet : Demande d'autorisation d'occuper la place du marché
            pour la fête du quartier

            Monsieur le Maire,
            Je viens vous demander l'autorisation d'occuper la place du marché le 15 janvier 2027.
            La facture de location des tentes sera payée par notre comité.
            Je vous prie d'agréer, Monsieur le Maire, mes salutations distinguées.

            Afi Mensah

            Pièces jointes :
            - Copie de la carte d'identité
            - Plan de la place
            """;

    private static final List<LetterParser.Option> TYPES = options("Demande d’autorisation", "Demande de document",
            "Réclamation", "Facture", "Candidature", "Contrat à signer", "Autre document");
    private static final List<LetterParser.Option> DEPARTMENTS = options("Direction", "Administration", "Finances",
            "Urbanisme", "État civil");

    @Test
    void ordinaryLetter_fillsEveryField() {
        Suggestion read = parse(LETTER);

        assertThat(read.readable()).isTrue();
        assertThat(read.subject())
                .isEqualTo("Demande d'autorisation d'occuper la place du marché pour la fête du quartier");
        assertThat(read.depositorName()).isEqualTo("Afi Mensah");
        assertThat(read.depositorPhone()).isEqualTo("+22890123456");
        assertThat(read.depositorEmail()).isEqualTo("afi.mensah@exemple.tg");
        assertThat(read.itemCount()).isEqualTo(2);
        assertThat(name(TYPES, read.requestTypeId())).isEqualTo("Demande d’autorisation");
        assertThat(name(DEPARTMENTS, read.departmentId())).isEqualTo("Urbanisme");
    }

    @Test
    void withoutAHeader_theSignatureNamesTheDepositor() {
        Suggestion read = parse("""
                République Togolaise
                Travail - Liberté - Patrie
                Lomé, le 3 mars 2026
                Objet : Plainte pour bruit de chantier
                Madame, Monsieur,
                Le chantier voisin travaille toute la nuit.
                Veuillez recevoir mes salutations.
                Le demandeur
                Mme Dédé LAWSON-BODY
                """);
        assertThat(read.depositorName()).isEqualTo("Dédé LAWSON-BODY");
        assertThat(name(TYPES, read.requestTypeId())).isEqualTo("Réclamation");
        assertThat(read.departmentId()).isNull();
        assertThat(read.itemCount()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            OBJET: Copie d'acte de naissance|Demande de document
            Objet - Candidature au poste de comptable|Candidature
            Objet : Demande de permis de construire|Demande d’autorisation
            Objet : Facture n° 2026-114|Facture
            Objet : Avenant au bail du local|Contrat à signer
            Objet : Invitation à la fête du quartier|
            """)
    void subject_choosesTheType_orLeavesItToTheAgent(String line, String type) {
        assertThat(name(TYPES, parse(line).requestTypeId())).isEqualTo(type);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Pièces jointes : 3|3
            P.J. : 4 documents|4
            PJ (2)|2
            Vous trouverez en pièce jointe mon dossier.|
            """)
    void attachments_areCounted(String line, Integer count) {
        assertThat(parse(line).itemCount()).isEqualTo(count);
    }

    @Test
    void misreadGreeting_isNotTheEndOfTheSubject() {
        assertThat(parse("Objet : Demande de stage\n\nonsieur le Maire,").subject()).isEqualTo("Demande de stage");
        assertThat(parse("Objet : Demande de stage\nau service technique").subject())
                .isEqualTo("Demande de stage au service technique");
    }

    @Test
    void contract_hasNoSubjectLine_itsTitleIsUsed() {
        Suggestion read = parse("""
                République Togolaise
                CONTRAT DE PRESTATION DE SERVICES
                Entre les soussignés :
                La société Atelier du Golfe, représentée par Koffi Agbo
                """);
        assertThat(read.subject()).isEqualTo("Contrat de prestation de services");
        assertThat(name(TYPES, read.requestTypeId())).isEqualTo("Contrat à signer");
        assertThat(read.depositorName()).isNull();
    }

    @Test
    void labels_winOverTheLayout() {
        assertThat(parse("FORMULAIRE DE DEMANDE\nNom : MENSAH\nPrénoms : Afi Akossiwa").depositorName())
                .isEqualTo("Afi Akossiwa MENSAH");
    }

    @Test
    void nothingReadable_suggestsNothing() {
        assertThat(parse("  \n ")).isEqualTo(Suggestion.NONE);
        assertThat(parse("~~ |] 4 .;\nxk 12 —")).isEqualTo(Suggestion.NONE);
    }

    private static Suggestion parse(String text) {
        return LetterParser.parse(text, new LetterParser.Context("Mairie de Novikopé", "TG", TYPES, DEPARTMENTS));
    }

    private static List<LetterParser.Option> options(String... names) {
        return Stream.of(names).map(name -> new LetterParser.Option(UUID.randomUUID(), name)).toList();
    }

    private static String name(List<LetterParser.Option> options, UUID id) {
        return options.stream().filter(option -> option.id().equals(id)).map(LetterParser.Option::name).findFirst()
                .orElse(null);
    }

    /** La lettre en PDF, avec son texte. */
    public static byte[] letter(String text) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(PDType0Font.load(document,
                        LetterParserTest.class.getResourceAsStream("/fonts/NotoSans-Regular.ttf")), 11);
                content.setLeading(18);
                content.newLineAtOffset(60, 780);
                for (String line : text.lines().toList()) {
                    content.showText(line);
                    content.newLine();
                }
                content.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }
}
