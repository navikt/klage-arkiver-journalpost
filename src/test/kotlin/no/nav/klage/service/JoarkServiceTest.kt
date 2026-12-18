package no.nav.klage.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.klage.clients.JoarkClient
import no.nav.klage.clients.klagelookup.KlageLookupClient
import no.nav.klage.clients.klagelookup.PersonResponse
import no.nav.klage.domain.KlageAnkeInput
import no.nav.klage.domain.KlageAnkeType
import no.nav.klage.kodeverk.innsendingsytelse.Innsendingsytelse
import no.nav.klage.kodeverk.innsendingsytelse.innsendingsytelseToAnkeEnhet
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

class JoarkServiceTest {
    private val joarkClient = mockk<JoarkClient>()
    private val klageLookupClient = mockk<KlageLookupClient>()
    private val service =
        JoarkService(
            joarkClient = joarkClient,
            pdfGenerator = mockk(),
            fileClient = mockk(),
            klageLookupClient = klageLookupClient,
        )
    private val ytelse = Innsendingsytelse.SYKDOM_I_FAMILIEN
    private val anke =
        KlageAnkeInput(
            id = "anke-1",
            identifikasjonsnummer = "klager",
            vedtak = "",
            dato = LocalDate.of(2026, 1, 1),
            begrunnelse = "",
            ytelse = "OMS",
            userSaksnummer = null,
            internalSaksnummer = null,
            sak = null,
            klageAnkeType = KlageAnkeType.ANKE,
            fullmektigId = "fullmektig",
            ettersendelseTilKa = null,
            innsendingsYtelseId = ytelse.id,
        )
    private val person =
        PersonResponse(
            foedselsnr = anke.identifikasjonsnummer,
            fornavn = "Test",
            mellomnavn = null,
            etternavn = "Person",
            sammensattNavn = "Test Person",
            kjoenn = null,
            doed = null,
            strengtFortrolig = false,
            strengtFortroligUtland = false,
            fortrolig = false,
            egenAnsatt = false,
            vergemaalEllerFremtidsfullmakt = false,
            sikkerhetstiltak = null,
        )

    @BeforeEach
    fun setup() {
        every { klageLookupClient.getPerson("fullmektig") } returns person.copy(foedselsnr = "fullmektig")
    }

    @ParameterizedTest
    @CsvSource("true, false", "false, true")
    fun `utelater journalfoerende enhet ved streng adressebeskyttelse hos klager`(
        strengtFortrolig: Boolean,
        strengtFortroligUtland: Boolean,
    ) {
        every { klageLookupClient.getPerson(anke.identifikasjonsnummer) } returns
            person.copy(strengtFortrolig = strengtFortrolig, strengtFortroligUtland = strengtFortroligUtland)

        assertThat(service.createPartialJournalpostWithoutDocuments(anke).journalfoerendeEnhet).isNull()
    }

    @Test
    fun `beholder ordinær ruting for en anke uten streng adressebeskyttelse`() {
        every { klageLookupClient.getPerson(anke.identifikasjonsnummer) } returns person

        assertThat(service.createPartialJournalpostWithoutDocuments(anke).journalfoerendeEnhet)
            .isEqualTo(innsendingsytelseToAnkeEnhet.getValue(ytelse).navn)
    }

    @Test
    fun `stopper journalføring når adressebeskyttelse ikke kan hentes`() {
        val failure = IllegalStateException("Lookup unavailable")
        every { klageLookupClient.getPerson(anke.identifikasjonsnummer) } throws failure

        assertThatThrownBy { service.createJournalpostAsSystemUser(anke) }.isSameAs(failure)
        verify(exactly = 0) { joarkClient.createJournalpostInJoarkAsSystemUser(any()) }
    }
}
