package edu.ncu.systemdesign.favorite;

import edu.ncu.systemdesign.auth.Member;
import edu.ncu.systemdesign.auth.MemberRepository;
import edu.ncu.systemdesign.common.AppException;
import edu.ncu.systemdesign.product.Item;
import edu.ncu.systemdesign.product.ProductDtos;
import edu.ncu.systemdesign.product.ItemRepository;
import edu.ncu.systemdesign.product.ProductService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FavoriteService {
    private final FavoriteRepository favorites;
    private final ItemRepository products;
    private final ProductService productService;
    private final MemberRepository users;

    public FavoriteService(FavoriteRepository favorites, ItemRepository products,
            ProductService productService, MemberRepository users) {
        this.favorites = favorites;
        this.products = products;
        this.productService = productService;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<ProductDtos.ProductView> list(int userId) {
        return favorites.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(favorite -> productService.view(favorite.getProduct())).toList();
    }

    @Transactional(readOnly = true)
    public FavoriteDtos.Check check(int userId, int productId) {
        return new FavoriteDtos.Check(favorites.findByUserIdAndProductId(userId, productId).isPresent());
    }

    @Transactional
    public FavoriteDtos.Added add(int userId, int productId) {
        Item product = products.findLockedById(productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "商品不存在"));
        if (product.isDeleted()) throw new AppException(HttpStatus.NOT_FOUND, "商品不存在");
        if (product.getSeller().getId().equals(userId)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "無法收藏自己的商品");
        }
        if (favorites.findByUserIdAndProductId(userId, productId).isPresent()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "已經收藏過此商品");
        }
        Member user = users.findById(userId)
                .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "需要登入"));
        Favorite favorite = new Favorite();
        favorite.setUser(user);
        favorite.setProduct(product);
        return new FavoriteDtos.Added("已加入收藏", FavoriteDtos.FavoriteView.from(
                favorites.saveAndFlush(favorite)));
    }

    @Transactional
    public FavoriteDtos.Message remove(int userId, int productId) {
        Favorite favorite = favorites.findByUserIdAndProductId(userId, productId)
                .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "未找到此收藏"));
        favorites.delete(favorite);
        return new FavoriteDtos.Message("已取消收藏");
    }
}
