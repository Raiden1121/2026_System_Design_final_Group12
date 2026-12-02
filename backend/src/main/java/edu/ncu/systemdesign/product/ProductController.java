package edu.ncu.systemdesign.product;

import edu.ncu.systemdesign.common.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService products;
    private final CurrentUser currentUser;

    public ProductController(ProductService products, CurrentUser currentUser) {
        this.products = products;
        this.currentUser = currentUser;
    }

    @GetMapping
    List<ProductDtos.ProductView> list(@RequestParam(required = false) Integer sellerId,
            @RequestParam(required = false) Integer excludeUserId) {
        return products.list(sellerId, excludeUserId);
    }

    @GetMapping("/my")
    List<ProductDtos.ProductView> mine() { return products.mine(currentUser.id()); }

    @GetMapping("/{id}")
    ProductDtos.ProductView get(@PathVariable int id) { return products.get(id); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ProductDtos.ProductView> create(@RequestParam Map<String, String> fields,
            @RequestPart(name = "images", required = false) List<MultipartFile> images) {
        return ResponseEntity.status(HttpStatus.CREATED).body(products.create(
                currentUser.id(), fields, images == null ? List.of() : images));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ProductDtos.ProductView update(@PathVariable int id, @RequestParam Map<String, String> fields,
            @RequestPart(name = "images", required = false) List<MultipartFile> images) {
        return products.update(currentUser.id(), id, fields, images == null ? List.of() : images);
    }

    @PatchMapping("/{id}/reserve")
    ProductDtos.ProductView reserve(@PathVariable int id) {
        return products.toggleReserve(currentUser.id(), id);
    }

    @DeleteMapping("/sold/all")
    ProductDtos.DeleteSoldResult deleteSold() { return products.deleteSold(currentUser.id()); }

    @DeleteMapping("/{id}")
    ProductDtos.Message delete(@PathVariable int id) { return products.delete(currentUser.id(), id); }
}
