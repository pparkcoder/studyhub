package com.studyhub.reservation.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studyhub.common.exception.BusinessException;
import com.studyhub.common.exception.ReservationErrorCode;
import com.studyhub.reservation.domain.Reservation;
import com.studyhub.reservation.domain.ReservationDuration;
import com.studyhub.reservation.dto.request.ReservationCreateRequest;
import com.studyhub.reservation.dto.request.ReservationMoveRequest;
import com.studyhub.reservation.dto.response.ReservationCreateResponse;
import com.studyhub.reservation.dto.response.ReservationResponse;
import com.studyhub.reservation.port.CafeInfo;
import com.studyhub.reservation.port.CafeInfoPort;
import com.studyhub.reservation.port.CafeLockPort;
import com.studyhub.reservation.port.MemberValidator;
import com.studyhub.reservation.port.SeatValidator;
import com.studyhub.reservation.repository.ReservationRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ReservationService {

	private final MemberValidator memberValidator;
	private final SeatValidator seatValidator;
	private final CafeLockPort cafeLockPort;
	private final ReservationRepository reservationRepository;
	private final CafeInfoPort cafeInfoPort;

	// MySQL의 기본 트랜잭션 격리 수준인 REPEATABLE READ에서는 락 이전의 첫 조회 시점 스냅샷을 계속 읽어 중복 예약이 발생함
	// READ COMMITTED로 조회마다 최신 스냅샷을 읽어, 락 획득 후의 중복 확인이 최신 상태를 보도록 함
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public ReservationCreateResponse reserve(Long memberId, ReservationCreateRequest request) {
		Long cafeId = request.getCafeId();
		Long seatId = request.getSeatId();
		LocalDateTime startTime = request.getStartTime();

		ReservationDuration duration = request.getDuration();

		validateMember(memberId);
		validateSeat(cafeId, seatId);

		LocalDateTime now = LocalDateTime.now();
		validateStartTime(now, startTime);
		cafeLockPort.lock(cafeId);
		LocalDateTime endTime = duration.calculateEndTime(startTime);

		// 같은 카페에 시간이 겹치는 내 예약이 있는지
		boolean existsOverlappingByMember = reservationRepository.existsActiveByMemberAndCafe(memberId, cafeId, now);
		if (existsOverlappingByMember) {
			throw new BusinessException(ReservationErrorCode.ALREADY_RESERVED_IN_CAFE);
		}

		// 해당 좌석의 시간이 겹치는 예약이 있는지
		boolean existsOverlapping = reservationRepository.existsOverlapping(seatId, startTime, endTime);
		if (existsOverlapping) {
			throw new BusinessException(ReservationErrorCode.ALREADY_RESERVED);
		}
		CafeInfo cafeInfo = cafeInfoPort.getCafeInfoBySeatId(seatId);
		Reservation reserve = Reservation.reserve(memberId, cafeId, seatId, startTime, duration,
			cafeInfo.getSeatNumber());
		Reservation savedReservation = reservationRepository.save(reserve);
		return ReservationCreateResponse.from(savedReservation);
	}

	// MySQL의 기본 트랜잭션 격리 수준인 REPEATABLE READ에서는 락 이전의 첫 조회 시점 스냅샷을 계속 읽어 중복 예약이 발생함
	// READ COMMITTED로 조회마다 최신 스냅샷을 읽어, 락 획득 후의 중복 확인이 최신 상태를 보도록 함
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public ReservationCreateResponse moveSeat(Long memberId, Long reservationId, ReservationMoveRequest request) {
		validateMember(memberId);
		Reservation reservation = validateReservation(memberId, reservationId);
		Long cafeId = reservation.getCafeId();
		Long seatId = reservation.getSeatId();
		Long newSeatId = request.getSeatId();
		LocalDateTime endTime = reservation.getEndTime();

		// 옮길 좌석이 같은 카페인지
		validateSeat(cafeId, newSeatId);

		// 같은 좌석인지
		if (seatId.equals(newSeatId)) {
			throw new BusinessException(ReservationErrorCode.SAME_SEAT_MOVE);
		}

		cafeLockPort.lock(cafeId);
		LocalDateTime newStartTime = reservation.resolveMoveStartTime(LocalDateTime.now());

		// 해당 좌석의 시간이 겹치는 예약이 있는지
		boolean existsOverlapping = reservationRepository.existsOverlapping(newSeatId, newStartTime, endTime);
		if (existsOverlapping) {
			throw new BusinessException(ReservationErrorCode.ALREADY_RESERVED);
		}
		reservation.cancel();
		CafeInfo cafeInfo = cafeInfoPort.getCafeInfoBySeatId(newSeatId);
		Reservation reserve = Reservation.moveSeat(memberId, cafeId, seatId, newSeatId, newStartTime, endTime,
			reservation.getDuration(), reservation.getSeatNumber(), cafeInfo.getSeatNumber());
		Reservation savedReservation = reservationRepository.save(reserve);
		return ReservationCreateResponse.from(savedReservation);
	}

	@Transactional
	public void cancel(Long memberId, Long reservationId) {
		Reservation reservation = validateReservation(memberId, reservationId);
		reservation.cancel();
	}

	@Transactional(readOnly = true)
	public List<ReservationResponse> findMyReservations(Long memberId) {
		LocalDateTime now = LocalDateTime.now();
		LocalDateTime startOfDay = now.toLocalDate().atStartOfDay();
		LocalDateTime endOfDay = startOfDay.plusDays(1);
		List<Reservation> todayReservations = reservationRepository.findTodayReservations(memberId, startOfDay,
			endOfDay);
		return toResponse(todayReservations, now);
	}

	@Transactional(readOnly = true)
	public List<ReservationResponse> findMyReservationsHistory(Long memberId) {
		LocalDateTime now = LocalDateTime.now();
		List<Reservation> allReservations = reservationRepository.findAllReservations(memberId);
		return toResponse(allReservations, now);
	}

	private void validateMember(Long memberId) {
		ReservationErrorCode errorCode = switch (memberValidator.validate(memberId)) {
			case NOT_FOUND -> ReservationErrorCode.MEMBER_NOT_FOUND;
			case WITHDRAWN -> ReservationErrorCode.WITHDRAWN_MEMBER;
			case VALID -> null;
		};
		if (errorCode != null) {
			throw new BusinessException(errorCode);
		}
	}

	private void validateSeat(Long cafeId, Long seatId) {
		ReservationErrorCode errorCode = switch (seatValidator.validate(cafeId, seatId)) {
			case NOT_FOUND -> ReservationErrorCode.SEAT_NOT_FOUND;
			case CAFE_MISMATCH -> ReservationErrorCode.SEAT_CAFE_MISMATCH;
			case DISABLED -> ReservationErrorCode.SEAT_DISABLED;
			case CAFE_DELETED -> ReservationErrorCode.CAFE_DELETED;
			case VALID -> null;
		};
		if (errorCode != null) {
			throw new BusinessException(errorCode);
		}
	}

	private Reservation validateReservation(Long memberId, Long reservationId) {
		Reservation reservation = reservationRepository.findById(reservationId)
			.orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));

		if (!reservation.isOwnedBy(memberId)) {
			throw new BusinessException(ReservationErrorCode.NOT_RESERVATION_OWNER);
		}
		if (reservation.isCancelled()) {
			throw new BusinessException(ReservationErrorCode.ALREADY_CANCELLED);
		}
		if (reservation.isEnded(LocalDateTime.now())) {
			throw new BusinessException(ReservationErrorCode.ALREADY_ENDED);
		}
		return reservation;
	}

	private void validateStartTime(LocalDateTime now, LocalDateTime startTime) {
		if (startTime.isBefore(now) || !startTime.toLocalDate().equals(now.toLocalDate())) {
			throw new BusinessException(ReservationErrorCode.INVALID_START_TIME);
		}
	}

	private List<ReservationResponse> toResponse(List<Reservation> reservations, LocalDateTime now) {
		List<Long> cafeIds = reservations
			.stream()
			.map(Reservation::getCafeId)
			.distinct()
			.toList();
		Map<Long, String> cafeName = cafeInfoPort.getCafeNameByCafeId(cafeIds);
		return reservations
			.stream()
			.map(r -> ReservationResponse.of(r, cafeName.get(r.getCafeId()), now))
			.toList();
	}
}
