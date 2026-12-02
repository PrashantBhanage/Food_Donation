package com.fooddonation.dao;

import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.enums.RequestStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface DonationRequestDao {
    long create(Connection connection, DonationRequest request) throws SQLException;
    Optional<DonationRequest> findById(Connection connection, long requestId) throws SQLException;
    Optional<DonationRequest> findByIdForUpdate(Connection connection, long requestId) throws SQLException;
    boolean existsForDonationAndReceiver(Connection connection, long donationId, long receiverId) throws SQLException;
    List<DonationRequest> findByDonationId(Connection connection, long donationId) throws SQLException;
    List<DonationRequest> findByReceiverId(Connection connection, long receiverId) throws SQLException;
    List<DonationRequest> findAll(Connection connection) throws SQLException;
    int updateStatus(Connection connection, long requestId, RequestStatus status) throws SQLException;
    int rejectOtherPendingRequests(Connection connection, long donationId,
                                   long acceptedRequestId) throws SQLException;
    int rejectPendingRequestsForDonation(Connection connection, long donationId) throws SQLException;
    int countPendingByDonationId(Connection connection, long donationId) throws SQLException;
}
