package com.isalvama.fresh_keep.modules.shopping_receipt.application.service;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.command.ProductCommand;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.command.ReProcessShoppingReceiptCommand;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.result.ShoppingReceiptResult;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.*;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.dto.*;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.service.dto.ProcessReceiptToRectifyDto;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.service.dto.RectifiedReceiptDto;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidShoppingReceiptConfirmationException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidShoppingReceiptException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.NonExistentShoppingReceiptException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ReceiptImage;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ShoppingReceipt;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ShoppingReceiptStatus;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.NonExistentReceiptImageException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.AssetId;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ReceiptImageId;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ShoppingReceiptId;
import com.isalvama.fresh_keep.modules.space.domain.model.value_object.SpaceId;
import com.isalvama.fresh_keep.modules.user.domain.model.value_object.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReProcessShoppingReceiptServiceTest {

    @Mock
    private SpaceLookUpPort spaceLookUpPort;
    @Mock
    private ProductCategoriesLookUpPort productCategoriesLookUpPort;
    @Mock
    private ReceiptImageRepositoryPort receiptImageRepositoryPort;
    @Mock
    private ImageStoragePort imageStoragePort;
    @Mock
    private LanguageResolver languageResolver;
    @Mock
    private AiShoppingReceiptProcessorPort aiShoppingReceiptProcessorPort;
    @Mock
    private ExtractionDataRectifier extractionDataRectifier;
    @Mock
    private StorageSpotSuggestionResolver storageSpotSuggestionResolver;
    @Mock
    private ShoppingReceiptRepositoryPort shoppingReceiptRepositoryPort;
    @Mock
    private ProductRegistrationPort productRegistrationPort;

    private final Clock clock = Clock.fixed(Instant.parse("2026-09-05T10:00:00Z"), ZoneOffset.UTC);

    private ReProcessShoppingReceiptService service;

    private final String receiptImageId = ReceiptImageId.create().toString();
    private final String shoppingReceiptId = ShoppingReceiptId.create().toString();
    private final String spaceId = SpaceId.create().toString();
    private final String creatorId = UserId.create().toString();
    private final LocalDate shoppingDate = LocalDate.of(2026, 9, 5);
    private final String storeName = "SuperMart";
    private final String language = "es";
    private final String resolvedLanguage = "Spanish";

    private final ProductCommand allProductCommand = new ProductCommand(
            LocalDate.of(2026, 9, 15), "Milk", "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD", false);
    private final ProductCommand flaggedProductCommand = new ProductCommand(
            LocalDate.of(2026, 9, 20), "Yogurt", "fridge-id", "DAIRY", BigDecimal.valueOf(2.0), "USD", false);

    private final ReProcessShoppingReceiptCommand command = new ReProcessShoppingReceiptCommand(
            shoppingReceiptId, receiptImageId, spaceId, creatorId, shoppingDate, storeName,
            List.of(flaggedProductCommand), List.of(allProductCommand), language
    );

    private final ReceiptImage receiptImage = ReceiptImage.create(AssetId.of("shopping_receipts/receipts/abc123"), "image/jpeg");

    private final ShoppingReceipt shoppingReceipt = ShoppingReceipt.reconstitute(
            ShoppingReceiptId.from(shoppingReceiptId),
            UserId.from(creatorId),
            SpaceId.from(spaceId),
            ReceiptImageId.from(receiptImageId),
            shoppingDate,
            storeName,
            ShoppingReceiptStatus.DRAFT
    );

    private final List<StorageSpotDto> storageSpots = List.of(StorageSpotDto.create("fridge-id", "Fridge", "FRIDGE"));
    private final CategoriesDto categories = new CategoriesDto(List.of("DAIRY"), List.of("USD"));

    private final String imageUrl = "https://cloudinary.com/signed-url";
    private final byte[] imageBytes = "fake-image-content".getBytes();

    private final ReceiptExtraction rawExtraction = new ReceiptExtraction(
            LocalDate.of(2026, 9, 5), "SuperMart", null,
            List.of(new ProductExtraction(LocalDate.of(2026, 9, 15), "Milk-Raw", "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD"))
    );

    private final RectifiedReceiptDto dateRectifiedExtraction = new RectifiedReceiptDto(
            LocalDate.of(2026, 9, 4),
            List.of(new ProductExtraction(LocalDate.of(2026, 9, 14), "Milk-DateRectified", "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD"))
    );

    private final List<ProductExtraction> resolvedProductExtractions = List.of(
            new ProductExtraction(LocalDate.of(2026, 9, 14), "Milk-Resolved", "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD")
    );

    private final List<RegisteredProductDto> registeredProducts = List.of(
            new RegisteredProductDto(UUID.randomUUID(), "Milk-Resolved", LocalDate.of(2026, 9, 14), "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD")
    );

    @BeforeEach
    void setUp() {
        service = new ReProcessShoppingReceiptService(
                spaceLookUpPort,
                productCategoriesLookUpPort,
                receiptImageRepositoryPort,
                imageStoragePort,
                languageResolver,
                aiShoppingReceiptProcessorPort,
                extractionDataRectifier,
                storageSpotSuggestionResolver,
                shoppingReceiptRepositoryPort,
                productRegistrationPort,
                clock
        );
    }

    private void stubHappyPath() {
        when(spaceLookUpPort.getStorageSpotsBySpaceIdAndParticipantId(any())).thenReturn(storageSpots);
        when(productCategoriesLookUpPort.getProductTypesAndMoneyCurrencyConstNames()).thenReturn(categories);
        when(languageResolver.resolve(any())).thenReturn(resolvedLanguage);
        when(receiptImageRepositoryPort.findById(ReceiptImageId.from(receiptImageId))).thenReturn(Optional.of(receiptImage));
        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(shoppingReceiptId))).thenReturn(Optional.of(shoppingReceipt));
        when(imageStoragePort.retrieveUrl(receiptImage.getAssetId().toString())).thenReturn(imageUrl);
        when(imageStoragePort.fetchImageBytes(imageUrl)).thenReturn(imageBytes);
        when(aiShoppingReceiptProcessorPort.reprocess(any())).thenReturn(rawExtraction);
        when(extractionDataRectifier.rectifyPurchaseDate(any(ProcessReceiptToRectifyDto.class))).thenReturn(dateRectifiedExtraction);
        when(storageSpotSuggestionResolver.resolve(any(), any())).thenReturn(resolvedProductExtractions);
        when(productRegistrationPort.registerProducts(any())).thenReturn(registeredProducts);
    }

    @Test
    void execute_throwsNonExistentShoppingReceiptExceptionWhenShoppingReceiptDoesNotExist() {
        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.empty());

        assertThrows(NonExistentShoppingReceiptException.class, () -> service.execute(command));

        verifyNoInteractions(receiptImageRepositoryPort, spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_throwsInvalidShoppingReceiptExceptionWhenCreatorIdDoesNotMatch() {

        final ShoppingReceipt shoppingReceiptWithDifCreatorId = ShoppingReceipt.reconstitute(
                ShoppingReceiptId.from(shoppingReceiptId),
                UserId.create(),
                SpaceId.from(spaceId),
                ReceiptImageId.from(receiptImageId),
                shoppingDate,
                storeName,
                ShoppingReceiptStatus.DRAFT
        );

        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.of(shoppingReceiptWithDifCreatorId));

        assertThrows(InvalidShoppingReceiptException.class, () -> service.execute(command));

        verifyNoInteractions(receiptImageRepositoryPort, spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_throwsInvalidShoppingReceiptExceptionWhenSpaceIdDoesNotMatch() {

        final ShoppingReceipt shoppingReceiptWithDifCreatorId = ShoppingReceipt.reconstitute(
                ShoppingReceiptId.from(shoppingReceiptId),
                UserId.from(creatorId),
                SpaceId.create(),
                ReceiptImageId.from(receiptImageId),
                shoppingDate,
                storeName,
                ShoppingReceiptStatus.DRAFT
        );

        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.of(shoppingReceiptWithDifCreatorId));

        assertThrows(InvalidShoppingReceiptException.class, () -> service.execute(command));

        verifyNoInteractions(receiptImageRepositoryPort, spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_throwsInvalidShoppingReceiptExceptionWhenReceiptImageIdDoesNotMatch() {

        final ShoppingReceipt shoppingReceiptWithDifCreatorId = ShoppingReceipt.reconstitute(
                ShoppingReceiptId.from(shoppingReceiptId),
                UserId.from(creatorId),
                SpaceId.from(spaceId),
                ReceiptImageId.create(),
                shoppingDate,
                storeName,
                ShoppingReceiptStatus.DRAFT
        );

        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.of(shoppingReceiptWithDifCreatorId));

        assertThrows(InvalidShoppingReceiptException.class, () -> service.execute(command));

        verifyNoInteractions(receiptImageRepositoryPort, spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_throwsInvalidShoppingReceiptConfirmationExceptionWhenReceiptImageIdDoesNotMatch() {

        final ShoppingReceipt shoppingReceiptWithDifCreatorId = ShoppingReceipt.reconstitute(
                ShoppingReceiptId.from(shoppingReceiptId),
                UserId.from(creatorId),
                SpaceId.from(spaceId),
                ReceiptImageId.from(receiptImageId),
                shoppingDate,
                storeName,
                ShoppingReceiptStatus.CONFIRMED
        );

        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.of(shoppingReceiptWithDifCreatorId));

        assertThrows(InvalidShoppingReceiptConfirmationException.class, () -> service.execute(command));

        verifyNoInteractions(receiptImageRepositoryPort, spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_throwsNonExistentReceiptImageExceptionWhenReceiptImageDoesNotExist() {
        when(shoppingReceiptRepositoryPort.getById(ShoppingReceiptId.from(command.shoppingReceiptId()))).thenReturn(Optional.of(shoppingReceipt));
        when(receiptImageRepositoryPort.findById(ReceiptImageId.from(receiptImageId))).thenReturn(Optional.empty());

        assertThrows(NonExistentReceiptImageException.class, () -> service.execute(command));

        verifyNoInteractions(spaceLookUpPort, productCategoriesLookUpPort, imageStoragePort, aiShoppingReceiptProcessorPort, languageResolver, extractionDataRectifier,
                storageSpotSuggestionResolver, productRegistrationPort);

        verify(shoppingReceiptRepositoryPort, never()).save(any(ShoppingReceipt.class));
        verify(shoppingReceiptRepositoryPort, never()).update(any(ShoppingReceipt.class));
    }

    @Test
    void execute_returnsResultAssembledFromRectifiedDataAndRegisteredProducts() {
        stubHappyPath();

        ArgumentCaptor<ShoppingReceipt> shoppingReceiptCaptor = ArgumentCaptor.forClass(ShoppingReceipt.class);

        ShoppingReceiptResult result = service.execute(command);

        verify(shoppingReceiptRepositoryPort).update(shoppingReceiptCaptor.capture());
        String expectedShoppingReceiptId = shoppingReceiptCaptor.getValue().getId().toString();

        assertEquals(expectedShoppingReceiptId, result.shoppingReceiptId());
        assertEquals(dateRectifiedExtraction.purchaseDate(), result.shoppingDate());
        assertEquals("SuperMart", result.storeName());

        assertEquals(1, result.products().size());
        assertEquals("Milk-Resolved", result.products().getFirst().productName());
        assertEquals(registeredProducts.getFirst().id().toString(), result.products().getFirst().id());

        assertEquals(1, result.storageSpots().size());
        assertEquals("fridge-id", result.storageSpots().getFirst().id());
        assertEquals("Fridge", result.storageSpots().getFirst().name());
        assertEquals("FRIDGE", result.storageSpots().getFirst().type());
    }

    @Test
    void execute_registersProductsFromTheResolvedExtractionNotTheRawOrDateRectifiedOne() {
        stubHappyPath();

        service.execute(command);

        ArgumentCaptor<List<RegisterProductDto>> registerDtosCaptor = ArgumentCaptor.forClass(List.class);
        verify(productRegistrationPort).registerProducts(registerDtosCaptor.capture());

        List<RegisterProductDto> registerDtos = registerDtosCaptor.getValue();
        assertEquals(1, registerDtos.size());
        assertEquals("Milk-Resolved", registerDtos.getFirst().productName());
        assertEquals(LocalDate.of(2026, 9, 14), registerDtos.getFirst().expirationDate());
    }

    @Test
    void execute_passesTheExpectedArgumentsToEachCollaborator() {
        stubHappyPath();

        service.execute(command);

        verify(spaceLookUpPort).getStorageSpotsBySpaceIdAndParticipantId(GetStorageSpotsDto.create(spaceId, creatorId));
        verify(imageStoragePort).retrieveUrl(receiptImage.getAssetId().toString());
        verify(imageStoragePort).fetchImageBytes(imageUrl);
        verify(languageResolver).resolve(language);

        ArgumentCaptor<ReprocessShoppingReceiptWithFlaggedProductsDto> reprocessDtoCaptor = ArgumentCaptor.forClass(ReprocessShoppingReceiptWithFlaggedProductsDto.class);
        verify(aiShoppingReceiptProcessorPort).reprocess(reprocessDtoCaptor.capture());
        ReprocessShoppingReceiptWithFlaggedProductsDto reprocessDto = reprocessDtoCaptor.getValue();
        assertArrayEquals(imageBytes, reprocessDto.imageBytes());
        assertEquals(receiptImage.getMimeType(), reprocessDto.mimeType());
        assertEquals(shoppingDate, reprocessDto.purchaseDate());
        assertEquals(storeName, reprocessDto.storeName());
        assertEquals(1, reprocessDto.productExtractions().size());
        assertEquals("Milk", reprocessDto.productExtractions().getFirst().productName());
        assertEquals(1, reprocessDto.flaggedProductExtractions().size());
        assertEquals("Yogurt", reprocessDto.flaggedProductExtractions().getFirst().productName());
        assertEquals(storageSpots, reprocessDto.storageSpots());
        assertSame(clock, reprocessDto.clock());
        assertEquals(categories.productTypes(), reprocessDto.productTypes());
        assertEquals(categories.moneyCurrencies(), reprocessDto.moneyCurrencies());
        assertEquals(resolvedLanguage, reprocessDto.language());

        ArgumentCaptor<ProcessReceiptToRectifyDto> rectifyDtoCaptor = ArgumentCaptor.forClass(ProcessReceiptToRectifyDto.class);
        verify(extractionDataRectifier).rectifyPurchaseDate(rectifyDtoCaptor.capture());
        assertEquals(rawExtraction.purchaseDate(), rectifyDtoCaptor.getValue().purchaseDate());
        assertEquals(rawExtraction.productExtractions(), rectifyDtoCaptor.getValue().productExtractions());
        assertSame(clock, rectifyDtoCaptor.getValue().clock());

        verify(storageSpotSuggestionResolver).resolve(dateRectifiedExtraction.productExtractions(), storageSpots);

        ArgumentCaptor<List<RegisterProductDto>> registerDtosCaptor = ArgumentCaptor.forClass(List.class);
        verify(productRegistrationPort).registerProducts(registerDtosCaptor.capture());
        RegisterProductDto registeredDto = registerDtosCaptor.getValue().getFirst();
        assertEquals(UUID.fromString(creatorId), registeredDto.creatorId());
        assertEquals("fridge-id", registeredDto.suggestedStorageSpotId());
        assertEquals("DAIRY", registeredDto.productType());
        assertEquals(BigDecimal.valueOf(1.5), registeredDto.priceAmount());
        assertEquals("USD", registeredDto.currency());
    }

    @Test
    void execute_returnsProductsSortedByExpirationDateAscendingWithNullsLast() {
        stubHappyPath();

        List<RegisteredProductDto> unsortedRegisteredProducts = List.of(
                new RegisteredProductDto(UUID.randomUUID(), "Yogurt", LocalDate.of(2026, 9, 20), "fridge-id", "DAIRY", BigDecimal.valueOf(2.0), "USD"),
                new RegisteredProductDto(UUID.randomUUID(), "Bread", null, "fridge-id", "BAKERY", BigDecimal.valueOf(1.0), "USD"),
                new RegisteredProductDto(UUID.randomUUID(), "Milk", LocalDate.of(2026, 9, 10), "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD")
        );
        when(productRegistrationPort.registerProducts(any())).thenReturn(unsortedRegisteredProducts);

        ShoppingReceiptResult result = service.execute(command);

        assertEquals(3, result.products().size());
        assertEquals("Milk", result.products().get(0).productName());
        assertEquals("Yogurt", result.products().get(1).productName());
        assertEquals("Bread", result.products().get(2).productName());
    }

    @Test
    void execute_sortsAlphabeticallyByNameWhenExpirationDatesMatch() {
        stubHappyPath();

        LocalDate sameExpirationDate = LocalDate.of(2026, 9, 20);
        List<RegisteredProductDto> unsortedRegisteredProducts = List.of(
                new RegisteredProductDto(UUID.randomUUID(), "Yogurt", sameExpirationDate, "fridge-id", "DAIRY", BigDecimal.valueOf(2.0), "USD"),
                new RegisteredProductDto(UUID.randomUUID(), "Milk", sameExpirationDate, "fridge-id", "DAIRY", BigDecimal.valueOf(1.5), "USD"),
                new RegisteredProductDto(UUID.randomUUID(), "Bread", sameExpirationDate, "fridge-id", "BAKERY", BigDecimal.valueOf(1.0), "USD")
        );
        when(productRegistrationPort.registerProducts(any())).thenReturn(unsortedRegisteredProducts);

        ShoppingReceiptResult result = service.execute(command);

        assertEquals(3, result.products().size());
        assertEquals("Bread", result.products().get(0).productName());
        assertEquals("Milk", result.products().get(1).productName());
        assertEquals("Yogurt", result.products().get(2).productName());
    }

    @Test
    void execute_updatesTheExistingShoppingReceiptWithTheRectifiedPurchaseDateAndStoreName() {
        stubHappyPath();

        service.execute(command);

        ArgumentCaptor<ShoppingReceipt> shoppingReceiptCaptor = ArgumentCaptor.forClass(ShoppingReceipt.class);
        verify(shoppingReceiptRepositoryPort).update(shoppingReceiptCaptor.capture());

        ShoppingReceipt savedReceipt = shoppingReceiptCaptor.getValue();
        assertEquals(UserId.from(creatorId), savedReceipt.getCreatorId());
        assertEquals(SpaceId.from(spaceId), savedReceipt.getSpaceId());
        assertEquals(ReceiptImageId.from(receiptImageId), savedReceipt.getReceiptImageId());
        assertEquals(dateRectifiedExtraction.purchaseDate(), savedReceipt.getPurchaseDate());
        assertEquals(storeName, savedReceipt.getStoreName());
    }
}
