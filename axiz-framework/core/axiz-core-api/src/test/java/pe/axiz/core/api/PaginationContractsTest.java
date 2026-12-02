package pe.axiz.core.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PaginationContractsTest {
  @Test
  void pageRequestsEnforceLimitsAndPreserveSortOnNextPage() {
    assertThrows(IllegalArgumentException.class, () -> PageRequest.of(-1, 20));
    assertThrows(IllegalArgumentException.class, () -> PageRequest.of(0, 0));
    assertThrows(IllegalArgumentException.class, () -> PageRequest.of(0, 501));
    assertThrows(IllegalArgumentException.class, () -> new PageRequest(0, 20, null));
    assertEquals(PageRequest.of(0, 20), PageRequest.first());
    assertEquals(500, PageRequest.of(0, 500).size());
    var sort = Sort.by("createdAt", Sort.Direction.DESC);
    var request = new PageRequest(3, 1, sort);
    assertEquals(3L, request.offset());
    assertEquals(new PageRequest(4, 1, sort), request.next());
    assertEquals(1_073_741_823_500L, PageRequest.of(Integer.MAX_VALUE, 500).offset());
  }

  @Test
  void metadataHandlesExactPartialEmptyAndUnknownTotals() {
    var first = PageRequest.of(0, 2);
    assertEquals(new PageMetadata(0, 2, 4, 2), PageMetadata.of(first, 4));
    assertEquals(new PageMetadata(0, 2, 5, 3), PageMetadata.of(first, 5));
    assertTrue(PageMetadata.of(first, 4).hasNext());
    assertFalse(PageMetadata.of(first.next(), 4).hasNext());
    assertFalse(PageMetadata.of(first.next().next(), 4).hasNext());
    assertFalse(PageMetadata.of(first, 0).hasNext());
    var unknown = PageMetadata.of(first, -1);
    assertEquals(-1, unknown.totalPages());
    assertEquals(-1L, unknown.totalElements());
    assertTrue(unknown.hasNext());
    assertFalse(PageMetadata.of(first, 1).hasNext());
  }

  @Test
  void pagesSnapshotItemsAndMappingPreservesMetadataAndCursor() {
    var items = new ArrayList<>(List.of("first", "next"));
    var metadata = PageMetadata.of(PageRequest.of(0, 2), -1);
    var page = new Page<>(items, metadata, "opaque-cursor");
    items.clear();
    assertEquals(List.of("first", "next"), page.content());
    assertThrows(UnsupportedOperationException.class, () -> page.content().clear());
    var mapped = page.map(String::length);
    assertEquals(List.of(5, 4), mapped.content());
    assertEquals(metadata, mapped.metadata());
    assertEquals("opaque-cursor", mapped.nextCursor());
    var response = PageResponse.from(page);
    assertEquals(page.content(), response.items());
    assertEquals(metadata, response.page());
    assertEquals("opaque-cursor", response.nextCursor());
    assertThrows(UnsupportedOperationException.class, () -> response.items().clear());
    var mutable = new ArrayList<>(List.of("a"));
    var direct = new PageResponse<>(mutable, metadata, null);
    mutable.clear();
    assertEquals(List.of("a"), direct.items());
    var empty = Page.empty(PageRequest.first());
    assertTrue(empty.content().isEmpty());
    assertEquals(0L, empty.metadata().totalElements());
    assertNull(empty.nextCursor());
    assertEquals(List.of("a"), Page.of(List.of("a"), PageRequest.first(), 1).content());
    assertThrows(IllegalArgumentException.class, () -> new Page<>(List.of(), null, null));
  }

  @Test
  void sortingParsesDirectionsAndRejectsUnsafeFieldNames() {
    assertFalse(Sort.unsorted().isSorted());
    assertEquals(List.of(), Sort.parse(List.of("", " ; ")).orders());
    var parsed = Sort.parse(List.of(" createdAt, DeSc ; account.id,asc", "name,unknown", "id"));
    assertTrue(parsed.isSorted());
    assertEquals(
        List.of(
            new Sort.Order("createdAt", Sort.Direction.DESC),
            new Sort.Order("account.id", Sort.Direction.ASC),
            new Sort.Order("name", Sort.Direction.ASC),
            new Sort.Order("id", Sort.Direction.ASC)),
        parsed.orders());
    var orders = new ArrayList<>(parsed.orders());
    var snapshot = new Sort(orders);
    orders.clear();
    assertEquals(parsed, snapshot);
    assertThrows(UnsupportedOperationException.class, () -> snapshot.orders().clear());
    for (String field : List.of("", "0id", "id desc", "id;drop", "a".repeat(65))) {
      assertThrows(IllegalArgumentException.class, () -> Sort.by(field, Sort.Direction.ASC));
    }
    assertTrue(Sort.by("a".repeat(64), Sort.Direction.ASC).isSorted());
    assertThrows(IllegalArgumentException.class, () -> Sort.by("id", null));
  }

  @Test
  void optionalResponseEnvelopeCopiesMetadata() {
    Map<String, Object> meta = new HashMap<>(Map.of("source", "test"));
    var response = new ApiResponse<>("payload", meta);
    meta.clear();
    assertEquals("payload", response.data());
    assertEquals(Map.of("source", "test"), response.meta());
    assertThrows(UnsupportedOperationException.class, () -> response.meta().clear());
    assertEquals(new ApiResponse<>("data", Map.of()), ApiResponse.of("data"));
    assertEquals(
        new ApiResponse<>("data", Map.of("correlationId", "request")),
        ApiResponse.of("data", "request"));
  }
}
