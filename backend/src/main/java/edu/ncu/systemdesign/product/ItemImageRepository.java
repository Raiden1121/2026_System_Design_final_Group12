package edu.ncu.systemdesign.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ItemImageRepository extends JpaRepository<ItemImage, Integer> {
    List<ItemImage> findByItem_IdOrderByDisplayOrderAsc(Integer itemId);

    @Modifying
    @Query("delete from ItemImage image where image.item.id = :itemId")
    int deleteByItemId(@Param("itemId") Integer itemId);

    @Modifying
    @Query("update ItemImage image set image.displayOrder = image.displayOrder + 1000 "
            + "where image.item.id = :itemId")
    int shiftDisplayOrdersForReplacement(@Param("itemId") Integer itemId);
}
