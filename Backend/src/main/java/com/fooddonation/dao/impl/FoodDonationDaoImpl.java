package com.fooddonation.dao.impl;

import com.fooddonation.dao.FoodDonationDao;
import com.fooddonation.models.FoodDonation;
import com.fooddonation.models.enums.DonationStatus;
import com.fooddonation.util.JdbcSupport;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL implementation of FoodDonationDao. */
public class FoodDonationDaoImpl implements FoodDonationDao {
    private static final String COLUMNS = "donation_id, donor_id, food_name, food_category, quantity, prepared_time, expiry_time, location, status";

    @Override public long create(Connection c,FoodDonation d)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="INSERT INTO food_donations (donor_id,food_name,food_category,quantity,prepared_time,expiry_time,location,status) VALUES (?,?,?,?,?,?,?,?)";
        try(PreparedStatement ps=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1,d.getDonorId());ps.setString(2,d.getFoodName());ps.setString(3,d.getFoodCategory());ps.setBigDecimal(4,d.getQuantity());
            ps.setTimestamp(5,Timestamp.valueOf(d.getPreparedTime()));ps.setTimestamp(6,Timestamp.valueOf(d.getExpiryTime()));
            ps.setString(7,d.getLocation());ps.setString(8,d.getStatus().name());ps.executeUpdate();return JdbcSupport.generatedId(ps);
        }
    }

    @Override public Optional<FoodDonation> findById(Connection c,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM food_donations WHERE donation_id=?")) {
            ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return rs.next()?Optional.of(map(rs)):Optional.empty();}
        }
    }

    @Override public Optional<FoodDonation> findByIdForUpdate(Connection c,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM food_donations WHERE donation_id=? FOR UPDATE")) {
            ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return rs.next()?Optional.of(map(rs)):Optional.empty();}
        }
    }

    @Override public List<FoodDonation> findByDonorId(Connection c,long id)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM food_donations WHERE donor_id=? ORDER BY donation_id DESC")) {
            ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return mapAll(rs);}
        }
    }

    @Override public List<FoodDonation> findAll(Connection c)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM food_donations ORDER BY donation_id DESC");ResultSet rs=ps.executeQuery()){return mapAll(rs);}
    }

    @Override public List<FoodDonation> findAvailable(Connection c,LocalDateTime asOf)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="SELECT "+COLUMNS+" FROM food_donations WHERE status IN (?,?) AND expiry_time>? ORDER BY expiry_time ASC";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1,DonationStatus.AVAILABLE.name());ps.setString(2,DonationStatus.REQUESTED.name());ps.setTimestamp(3,Timestamp.valueOf(asOf));
            try(ResultSet rs=ps.executeQuery()){return mapAll(rs);}
        }
    }

    @Override public List<FoodDonation> searchAvailableByLocation(Connection c,String location,LocalDateTime asOf)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="SELECT "+COLUMNS+" FROM food_donations WHERE status IN (?,?) AND expiry_time>? AND LOWER(location) LIKE LOWER(?) ORDER BY expiry_time ASC";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1,DonationStatus.AVAILABLE.name());ps.setString(2,DonationStatus.REQUESTED.name());ps.setTimestamp(3,Timestamp.valueOf(asOf));ps.setString(4,"%"+location.trim()+"%");
            try(ResultSet rs=ps.executeQuery()){return mapAll(rs);}
        }
    }

    @Override public int updateStatus(Connection c,long id,DonationStatus status)throws SQLException {
        JdbcSupport.requireConnection(c);
        try(PreparedStatement ps=c.prepareStatement("UPDATE food_donations SET status=? WHERE donation_id=?")) {
            ps.setString(1,status.name());ps.setLong(2,id);return ps.executeUpdate();
        }
    }

    @Override public int markExpired(Connection c,LocalDateTime asOf)throws SQLException {
        JdbcSupport.requireConnection(c);
        String sql="UPDATE food_donations SET status=? WHERE status IN (?,?) AND expiry_time<=?";
        try(PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setString(1,DonationStatus.EXPIRED.name());ps.setString(2,DonationStatus.AVAILABLE.name());
            ps.setString(3,DonationStatus.REQUESTED.name());ps.setTimestamp(4,Timestamp.valueOf(asOf));return ps.executeUpdate();
        }
    }

    private List<FoodDonation> mapAll(ResultSet rs)throws SQLException {
        List<FoodDonation> list=new ArrayList<>();while(rs.next())list.add(map(rs));return list;
    }
    private FoodDonation map(ResultSet rs)throws SQLException {
        Timestamp prepared=rs.getTimestamp("prepared_time");Timestamp expiry=rs.getTimestamp("expiry_time");
        return new FoodDonation(rs.getLong("donation_id"),rs.getLong("donor_id"),rs.getString("food_name"),rs.getString("food_category"),
                rs.getBigDecimal("quantity"),prepared.toLocalDateTime(),expiry.toLocalDateTime(),rs.getString("location"),DonationStatus.valueOf(rs.getString("status")));
    }
}
