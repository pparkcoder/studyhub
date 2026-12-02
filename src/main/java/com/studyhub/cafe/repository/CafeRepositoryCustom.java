package com.studyhub.cafe.repository;

import java.util.List;

import com.studyhub.cafe.domain.Cafe;
import com.studyhub.cafe.dto.response.CafeMainImage;
import com.studyhub.cafe.dto.response.CafeSeatCount;

public interface CafeRepositoryCustom {
	List<Cafe> search(String region, String keyword);

	List<CafeSeatCount> countSeatsByCafeIds(List<Long> cafeIds);

	List<CafeMainImage> findMainImagesByCafeIds(List<Long> cafeIds);
}
