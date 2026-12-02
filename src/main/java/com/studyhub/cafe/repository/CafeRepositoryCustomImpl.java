package com.studyhub.cafe.repository;

import static com.studyhub.cafe.domain.QCafe.*;
import static com.studyhub.cafe.domain.QCafeImage.*;
import static com.studyhub.cafe.domain.QSeat.*;

import java.util.List;

import org.springframework.util.StringUtils;

import com.querydsl.core.BooleanBuilder;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.studyhub.cafe.domain.Cafe;
import com.studyhub.cafe.domain.CafeStatus;
import com.studyhub.cafe.domain.QCafeImage;
import com.studyhub.cafe.dto.response.CafeMainImage;
import com.studyhub.cafe.dto.response.CafeSeatCount;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CafeRepositoryCustomImpl implements CafeRepositoryCustom {

	private final JPAQueryFactory queryFactory;

	@Override
	public List<Cafe> search(String region, String keyword) {
		BooleanBuilder builder = new BooleanBuilder();
		builder.and(cafe.status.eq(CafeStatus.ACTIVE));
		builder.and(StringUtils.hasText(region) ? cafe.region.eq(region) : null);
		builder.and(StringUtils.hasText(keyword) ? cafe.name.contains(keyword) : null);

		return queryFactory
			.selectFrom(cafe)
			.where(builder)
			.orderBy(cafe.createdDate.desc())
			.fetch();

	}

	@Override
	public List<CafeSeatCount> countSeatsByCafeIds(List<Long> cafeIds) {
		return queryFactory
			.select(Projections.constructor(CafeSeatCount.class,
				seat.cafe.id,
				seat.count()))
			.from(seat)
			.where(seat.cafe.id.in(cafeIds))
			.groupBy(seat.cafe.id)
			.fetch();
	}

	@Override
	public List<CafeMainImage> findMainImagesByCafeIds(List<Long> cafeIds) {
		QCafeImage sub = new QCafeImage("sub");

		return queryFactory
			.select(Projections.constructor(CafeMainImage.class,
				cafeImage.cafe.id,
				cafeImage.imageUrl))
			.from(cafeImage)
			.where(
				cafeImage.cafe.id.in(cafeIds),
				cafeImage.sortOrder.eq(
					JPAExpressions
						.select(sub.sortOrder.min())
						.from(sub)
						.where(sub.cafe.id.eq(cafeImage.cafe.id)))
			)
			.fetch();
	}
}
