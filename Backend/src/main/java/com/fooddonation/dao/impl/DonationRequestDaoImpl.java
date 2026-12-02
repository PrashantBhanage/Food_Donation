package com.fooddonation.dao.impl;

import com.fooddonation.dao.DonationRequestDao;
import com.fooddonation.models.DonationRequest;
import com.fooddonation.models.enums.RequestStatus;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of DonationRequestDao. */
public class DonationRequestDaoImpl implements DonationRequestDao {
    private static final String COLUMNS="request_id, donation_id, receiver_id, request_date, status";

    @Override public long create(Connection c,DonationRequest r)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="INSERT INTO donation_requests (donation_id,receiver_id,status) VALUES (?,?,?)";
        try(PreparedStatement ps=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1,r.getDonationId());ps.setLong(2,r.getReceiverId());ps.setString(3,r.getStatus().name());ps.executeUpdate();return JdbcSupport.generatedId(ps);
        }
    }
    @Override public Optional<DonationRequest> findById(Connection c,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM donation_requests WHERE request_id=?")) {
            ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return rs.next()?Optional.of(map(rs)):Optional.empty();}
        }
    }
    @Override public Optional<DonationRequest> findByIdForUpdate(Connection c,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM donation_requests WHERE request_id=? FOR UPDATE")) {
            ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return rs.next()?Optional.of(map(rs)):Optional.empty();}
        }
    }
    @Override public boolean existsForDonationAndReceiver(Connection c,long donationId,long receiverId)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="SELECT 1 FROM donation_requests WHERE donation_id=? AND receiver_id=? LIMIT 1";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setLong(1,donationId);ps.setLong(2,receiverId);
            try(ResultSet rs=ps.executeQuery()){return rs.next();}
        }
    }
    @Override public List<DonationRequest> findByDonationId(Connection c,long id)throws SQLException {
        return findMany(c,"SELECT "+COLUMNS+" FROM donation_requests WHERE donation_id=? ORDER BY request_date DESC",id);
    }
    @Override public List<DonationRequest> findByReceiverId(Connection c,long id)throws SQLException {
        return findMany(c,"SELECT "+COLUMNS+" FROM donation_requests WHERE receiver_id=? ORDER BY request_date DESC",id);
    }
    @Override public List<DonationRequest> findAll(Connection c)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM donation_requests ORDER BY request_date DESC");ResultSet rs=ps.executeQuery()){return mapAll(rs);}
    }
    @Override public int updateStatus(Connection c,long id,RequestStatus status)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("UPDATE donation_requests SET status=? WHERE request_id=?")) {
            ps.setString(1,status.name());ps.setLong(2,id);return ps.executeUpdate();
        }
    }
    @Override public int rejectOtherPendingRequests(Connection c,long donationId,long acceptedRequestId)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="UPDATE donation_requests SET status=? WHERE donation_id=? AND request_id<>? AND status=?";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1,RequestStatus.REJECTED.name());ps.setLong(2,donationId);ps.setLong(3,acceptedRequestId);
            ps.setString(4,RequestStatus.PENDING.name());return ps.executeUpdate();
        }
    }
    @Override public int rejectPendingRequestsForDonation(Connection c,long donationId)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="UPDATE donation_requests SET status=? WHERE donation_id=? AND status=?";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1,RequestStatus.REJECTED.name());ps.setLong(2,donationId);
            ps.setString(3,RequestStatus.PENDING.name());return ps.executeUpdate();
        }
    }
    @Override public int countPendingByDonationId(Connection c,long donationId)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="SELECT COUNT(*) FROM donation_requests WHERE donation_id=? AND status=?";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setLong(1,donationId);ps.setString(2,RequestStatus.PENDING.name());
            try(ResultSet rs=ps.executeQuery()){return rs.next()?rs.getInt(1):0;}
        }
    }

    private List<DonationRequest> findMany(Connection c,String sql,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement(sql)){ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return mapAll(rs);}}
    }
    private List<DonationRequest> mapAll(ResultSet rs)throws SQLException {
        List<DonationRequest> list=new ArrayList<>();while(rs.next())list.add(map(rs));return list;
    }
    private DonationRequest map(ResultSet rs)throws SQLException {
        Timestamp date=rs.getTimestamp("request_date");
        return new DonationRequest(rs.getLong("request_id"),rs.getLong("donation_id"),rs.getLong("receiver_id"),date.toLocalDateTime(),RequestStatus.valueOf(rs.getString("status")));
    }
}
