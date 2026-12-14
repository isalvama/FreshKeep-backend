package com.isalvama.fresh_keep.modules.shopping_receipt.application.service;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.command.ProcessNewShoppingReceiptCommand;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.result.ProcessNewShoppingReceiptResult;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.*;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.dto.*;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.service.dto.ProcessReceiptToRectifyDto;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.service.dto.RectifiedReceiptDto;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ReceiptImage;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidReceiptImageException;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.exception.ShoppingReceiptPersistenceException;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.web.FileUploadValidator;
import com.isalvama.fresh_keep.shared.infrastructure.exception.ImageStorageException;
import com.isalvama.fresh_keep.shared.infrastructure.exception.InfrastructureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProcessNewShoppingReceiptServiceTest {

    @Mock
    private FileUploadValidator fileValidator;
    @Mock
    private SpaceLookUpPort spaceLookUpPort;
    @Mock
    private ProductCategoriesLookUpPort productCategoriesLookUpPort;
    @Mock
    private AiShoppingReceiptProcessorPort shoppingReceiptProcessorPort;
    @Mock
    private AiReceiptExtractionReviewerPort extractionReviewerPort;
    @Mock
    private ImageStoragePort imageStoragePort;
    @Mock
    private ShoppingReceiptDraftSaver shoppingReceiptDraftSaver;
    @Mock
    private ExtractionDataRectifier extractionDataRectifier;
    @Mock
    private StorageSpotSuggestionResolver spotSuggestionResolver;
    @Mock
    private LanguageResolver languageResolver;

    private final Clock clock = Clock.fixed(Instant.parse("2026-09-01T10:00:00Z"), ZoneOffset.UTC);

    private ProcessNewShoppingReceiptService service;

    private final MultipartFile file = new MockMultipartFile("file", "receipt.jpg", "image/jpeg", "fake-image-content".getBytes());
    private final String creatorId = "11111111-1111-1111-1111-111111111111";
    private final String spaceId = "22222222-2222-2222-2222-222222222222";
    private final String language = "es";
    private final String resolvedLanguage = "Spanish";
    private final ProcessNewShoppingReceiptCommand command = new ProcessNewShoppingReceiptCommand(file, creatorId, spaceId, language);

    private final List<StorageSpotDto> storageSpots = List.of(StorageSpotDto.create("fridge-id", "Fridge", "FRIDGE"));
    private final CategoriesDto categories = new CategoriesDto(List.of("DAIRY"), List.of("USD"));

    private final ReceiptExtraction rawExtraction = new ReceiptExtraction(
            LocalDate.of(2026, 9, 2), "SuperMart", null,
            List.of(new ProductExtraction(LocalDate.of(2026, 9, 10), "Milk-Raw", "fridge-id", "DAIRY", BigDecimal.valueOf(2.5), "USD"))
    );

    private final RectifiedReceiptDto dateRectifiedExtraction = new RectifiedReceiptDto(
            LocalDate.of(2026, 9, 1),
            List.of(new ProductExtraction(LocalDate.of(2026, 9, 9), "Milk-DateRectified", "fridge-id", "DAIRY", BigDecimal.valueOf(2.5), "USD"))
    );

    private final List<ProductExtraction> resolvedProductExtractions = List.of(
            new ProductExtraction(LocalDate.of(2026, 9, 9), "Milk-Resolved", "fridge-id", "DAIRY", BigDecimal.valueOf(2.5), "USD")
    );

    @BeforeEach
    void setUp() {
        service = new ProcessNewShoppingReceiptService(
                fileValidator,
                spaceLookUpPort,
                productCategoriesLookUpPort,
                languageResolver,
                shoppingReceiptProcessorPort,
                extractionReviewerPort,
                imageStoragePort,
                extractionDataRectifier,
                spotSuggestionResolver,
                shoppingReceiptDraftSaver,
                clock
        );
    }

    private void stubHappyPath() {
        when(spaceLookUpPort.getStorageSpotsBySpaceIdAndParticipantId(any())).thenReturn(storageSpots);
        when(productCategoriesLookUpPort.getProductTypesAndMoneyCurrencyConstNames()).thenReturn(categories);
        when(languageResolver.resolve(any())).thenReturn(resolvedLanguage);
        when(shoppingReceiptProcessorPort.process(any())).thenReturn(rawExtraction);
        when(extractionDataRectifier.rectifyPurchaseDate(any(ProcessReceiptToRectifyDto.class))).thenReturn(dateRectifiedExtraction);
        when(spotSuggestionResolver.resolve(any(), any())).thenReturn(resolvedProductExtractions);
        when(extractionReviewerPort.review(any())).thenReturn(List.of());
        when(imageStoragePort.upload(any(), any())).thenReturn("shopping_receipts/receipts/abc123");
    }

    @Test
    void execute_doesNotCallAnyInjectedClassWhenFileValidatorThrowsInvalidReceiptImageException() {
        MockMultipartFile invalidFile = new MockMultipartFile(
                "file", "not-an-image.jpg", "image/jpeg", new byte[]{1, 2, 3, 4, 5});
        doThrow(InvalidReceiptImageException.class).when(fileValidator).validate(any(MultipartFile.class));
        ProcessNewShoppingReceiptCommand invalidFileCommand = new ProcessNewShoppingReceiptCommand(invalidFile, creatorId, spaceId, language);

        assertThrows(InvalidReceiptImageException.class, () -> service.execute(invalidFileCommand));

        verify(fileValidator).validate(invalidFile);

        verifyNoInteractions(spaceLookUpPort, productCategoriesLookUpPort, languageResolver, shoppingReceiptProcessorPort,
                extractionReviewerPort, imageStoragePort, extractionDataRectifier, spotSuggestionResolver,
                shoppingReceiptDraftSaver);
    }

    @Test
    void execute_throwsInvalidReceiptImageExceptionWhenFileIsEmpty() {
        MultipartFile emptyFile = new MockMultipartFile("file", "receipt.jpg", "image/jpeg", new byte[0]);
        ProcessNewShoppingReceiptCommand emptyFileCommand = new ProcessNewShoppingReceiptCommand(emptyFile, creatorId, spaceId, language);

        assertThrows(InvalidReceiptImageException.class, () -> service.execute(emptyFileCommand));

        verifyNoInteractions(fileValidator, spaceLookUpPort, productCategoriesLookUpPort, languageResolver, shoppingReceiptProcessorPort,
                extractionReviewerPort, imageStoragePort, extractionDataRectifier, spotSuggestionResolver,
                shoppingReceiptDraftSaver);
    }

    @Test
    void execute_returnsResultAssembledFromEachCollaborator() {
        stubHappyPath();

        ProductReviewFlag flag = new ProductReviewFlag(resolvedProductExtractions.getFirst(), "expiration date looks off");
        when(extractionReviewerPort.review(any())).thenReturn(List.of(flag));

        ArgumentCaptor<ReceiptImage> receiptImageCaptor = ArgumentCaptor.forClass(ReceiptImage.class);

        ProcessNewShoppingReceiptResult result = service.execute(command);

        verify(fileValidator).validate(file);
        verify(shoppingReceiptDraftSaver).saveDraft(receiptImageCaptor.capture(), any());
        String expectedReceiptImageId = receiptImageCaptor.getValue().getId().toString();

        assertEquals(expectedReceiptImageId, result.receiptImageId());
        assertNotNull(result.shoppingReceiptId());
        assertEquals(dateRectifiedExtraction.purchaseDate(), result.purchaseShoppingDate());
        assertEquals("SuperMart", result.storeName());

        assertEquals(1, result.storageSpotResults().size());
        assertEquals("fridge-id", result.storageSpotResults().getFirst().id());
        assertEquals("Fridge", result.storageSpotResults().getFirst().name());
        assertEquals("FRIDGE", result.storageSpotResults().getFirst().type());

        assertEquals(1, result.productExtractions().size());
        assertEquals("Milk-Resolved", result.productExtractions().getFirst().productName());

        assertEquals(1, result.flaggedProducts().size());
        assertEquals("Milk-Resolved", result.flaggedProducts().getFirst().productName());
    }

    @Test
    void execute_passesTheExpectedArgumentsToEachCollaborator() {
        stubHappyPath();

        service.execute(command);

        verify(fileValidator).validate(file);
        verify(spaceLookUpPort).getStorageSpotsBySpaceIdAndParticipantId(GetStorageSpotsDto.create(spaceId, creatorId));
        verify(languageResolver).resolve(language);

        ArgumentCaptor<ProcessNewShoppingReceiptDto> processDtoCaptor = ArgumentCaptor.forClass(ProcessNewShoppingReceiptDto.class);
        verify(shoppingReceiptProcessorPort).process(processDtoCaptor.capture());
        assertSame(file, processDtoCaptor.getValue().file());
        assertEquals(storageSpots, processDtoCaptor.getValue().storageSpots());
        assertSame(clock, processDtoCaptor.getValue().clock());
        assertEquals(categories.productTypes(), processDtoCaptor.getValue().productTypes());
        assertEquals(categories.moneyCurrencies(), processDtoCaptor.getValue().moneyCurrencies());
        assertEquals(resolvedLanguage, processDtoCaptor.getValue().language());

        ArgumentCaptor<ProcessReceiptToRectifyDto> rectifyDtoCaptor = ArgumentCaptor.forClass(ProcessReceiptToRectifyDto.class);
        verify(extractionDataRectifier).rectifyPurchaseDate(rectifyDtoCaptor.capture());
        assertEquals(rawExtraction.purchaseDate(), rectifyDtoCaptor.getValue().purchaseDate());
        assertEquals(rawExtraction.productExtractions(), rectifyDtoCaptor.getValue().productExtractions());
        assertSame(clock, rectifyDtoCaptor.getValue().clock());

        verify(spotSuggestionResolver).resolve(dateRectifiedExtraction.productExtractions(), storageSpots);

        ArgumentCaptor<ReviewNewShoppingReceiptDto> reviewDtoCaptor = ArgumentCaptor.forClass(ReviewNewShoppingReceiptDto.class);
        verify(extractionReviewerPort).review(reviewDtoCaptor.capture());
        assertEquals(storageSpots, reviewDtoCaptor.getValue().storageSpots());
        assertEquals(resolvedProductExtractions, reviewDtoCaptor.getValue().productExtractions());
        assertEquals(dateRectifiedExtraction.purchaseDate(), reviewDtoCaptor.getValue().shoppingDate());

        verify(imageStoragePort).upload(file, "shopping_receipts/receipts");
    }

    @Test
    void execute_fallsBackToAnEmptyReviewListWhenTheReviewerThrowsAnInfrastructureException() {
        stubHappyPath();
        when(extractionReviewerPort.review(any())).thenThrow(new InfrastructureException("AI reviewer is unreachable"));

        ProcessNewShoppingReceiptResult result = service.execute(command);

        verify(fileValidator).validate(file);
        assertEquals(List.of(), result.flaggedProducts());
        verify(imageStoragePort).upload(file, "shopping_receipts/receipts");
        verify(shoppingReceiptDraftSaver).saveDraft(any(), any());
        assertEquals(1, result.productExtractions().size());
    }

    @Test
    void execute_deletesTheUploadedImageWhenTheDraftCannotBeSaved() {
        stubHappyPath();
        doThrow(new ShoppingReceiptPersistenceException("db is down"))
                .when(shoppingReceiptDraftSaver).saveDraft(any(), any());

        assertThrows(ShoppingReceiptPersistenceException.class, () -> service.execute(command));

        verify(imageStoragePort).delete("shopping_receipts/receipts/abc123");
    }

    @Test
    void execute_stillPropagatesTheOriginalFailureWhenTheImageCompensationFails() {
        stubHappyPath();
        doThrow(new ShoppingReceiptPersistenceException("db is down"))
                .when(shoppingReceiptDraftSaver).saveDraft(any(), any());
        doThrow(new ImageStorageException("cloudinary is down")).when(imageStoragePort).delete(any());

        assertThrows(ShoppingReceiptPersistenceException.class, () -> service.execute(command));

        verify(imageStoragePort).delete("shopping_receipts/receipts/abc123");
    }
}
