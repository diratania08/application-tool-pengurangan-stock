package id.co.itasoft.dira.traill.plugin.we.process.dao;

import org.joget.apps.app.service.AppUtil;
import org.joget.commons.util.LogUtil;

import id.co.itasoft.dira.traill.plugin.we.process.dao.PenguranganStockDao.DataBarangModel;

import javax.sql.DataSource;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class PenguranganStockDao {

    public static class DataBarangModel {
        private String idProduk;
        private int qty;
        private int stok;

        public DataBarangModel(String idProduk, int qty, int stok) {
            this.idProduk = idProduk;
            this.qty = qty;
            this.stok = stok;
        }

        public String getIdProduk() { return idProduk; }
        public int getQty() { return qty; }
        public int getStok() { return stok; }
    }

    public List<DataBarangModel> getDataBarang(String requestId) {
        List<DataBarangModel> list = new ArrayList<>();
        String sql =
            "SELECT amp.c_id_produk, " +
            "       IFNULL(SUM(aq.c_quantity),0) AS quantity, " +
            "       IFNULL(amp.c_stok,0) AS c_stok " +
            "FROM app_fd_am_qty aq " +
            "JOIN app_fd_am_manage_produk amp ON amp.c_id_produk = aq.c_id_produk " +
            "WHERE aq.c_request_id = ? " +
            "GROUP BY amp.c_id_produk, amp.c_stok";

        try (Connection con = getDataSource().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new DataBarangModel(
                        rs.getString("c_id_produk"),
                        rs.getInt("quantity"),
                        rs.getInt("c_stok")
                    ));
                }
                LogUtil.info(getClass().getName(), "Data barang ditemukan: " + list.size());
            }
        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getDataBarang()");
        }
        return list;
    }

    public String getStatusRequest(String requestId) {
        String status = "";
        String sql = "SELECT c_status FROM app_fd_am_requester WHERE id = ? LIMIT 1";

        try (Connection con = getDataSource().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) status = rs.getString("c_status");
            }
        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getStatusRequest()");
        }
        return (status != null) ? status.trim().toLowerCase() : "";
    }

    public void updateStock(String idProduk, int stokBaru) {
        String sql = "UPDATE app_fd_am_manage_produk SET c_stok = ? WHERE c_id_produk = ?";
        try (Connection con = getDataSource().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setInt(1, stokBaru);
            ps.setString(2, idProduk);
            ps.executeUpdate();

            LogUtil.info(getClass().getName(),
                "Stok produk " + idProduk + " diperbarui menjadi " + stokBaru);

        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error updateStock()");
        }
    }

    public void prosesStok(String requestId, String status) {
        List<DataBarangModel> listBarang = getDataBarang(requestId);

        for (DataBarangModel data : listBarang) {
            String idProduk = data.getIdProduk();
            int stokTerkini = getStokTerkini(idProduk);
            int qtyTerbaru = getQtyTerbaru(idProduk, requestId);
            int qtySebelumnya = getQuantityTemp(idProduk, requestId);
            int stokBaru = stokTerkini;

            try {
                switch (status) {
                    case "approve":
                        LogUtil.info(getClass().getName(),
                            "[APPROVED] Tidak ubah stok untuk " + idProduk);
                        break;

                    case "reject":
                        stokBaru = stokTerkini + qtyTerbaru;
                        updateStock(idProduk, stokBaru);
                        LogUtil.info(getClass().getName(),
                            "[REJECTED] Kembalikan stok +" + qtyTerbaru + " → " + stokBaru);
                        break;

                    case "revisi":
                        if (qtySebelumnya > 0) {
                            int selisih = qtyTerbaru - qtySebelumnya;
                            stokBaru = stokTerkini - selisih;
                            LogUtil.info(getClass().getName(),
                                "[REVISI LAMA] Qty lama:" + qtySebelumnya +
                                ", Qty baru:" + qtyTerbaru +
                                ", Selisih:" + selisih +
                                ", Stok baru:" + stokBaru);
                        } else {
                            stokBaru = stokTerkini - qtyTerbaru;
                            LogUtil.info(getClass().getName(),
                                "[REVISI BARU] Produk baru ditambahkan. Kurangi stok " + qtyTerbaru);
                        }
                        updateStock(idProduk, stokBaru);
                        updateQuantityTemp(idProduk, requestId, qtyTerbaru);
                        break;

                    default:
                        if (qtyTerbaru > 0) {
                            stokBaru = stokTerkini - qtyTerbaru;
                            updateStock(idProduk, stokBaru);
                            LogUtil.info(getClass().getName(),
                                "[DIAJUKAN] Kurangi stok " + qtyTerbaru + " → " + stokBaru);
                            updateQuantityTemp(idProduk, requestId, qtyTerbaru);
                        }
                        break;
                }
            } catch (Exception e) {
                LogUtil.error(getClass().getName(), e,
                    "Error saat proses stok produk " + idProduk);
            }
        }
    }

    public int getQtyTerbaru(String idProduk, String requestId) {
        int totalQty = 0;
        String sql =
            "SELECT IFNULL(SUM(c_quantity), 0) AS totalQty " +
            "FROM app_fd_am_qty " +
            "WHERE c_id_produk = ? AND c_request_id = ?";

        try (Connection con = getDataSource().getConnection();
            PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, idProduk);
            ps.setString(2, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) totalQty = rs.getInt("totalQty");
            }

        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getQtyTerbaru()");
        }
        return totalQty;
    }

    public int getQuantityTemp(String idProduk, String requestId) {
        int qtyTemp = 0;
        String sql =
            "SELECT IFNULL(SUM(c_quantity_temp), 0) AS totalTemp " +
            "FROM app_fd_am_qty " +
            "WHERE c_id_produk = ? AND c_request_id = ?";

        try (Connection con = getDataSource().getConnection();
            PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, idProduk);
            ps.setString(2, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) qtyTemp = rs.getInt("totalTemp");
            }

            LogUtil.info(getClass().getName(),
                "[INFO] Quantity_temp untuk " + idProduk + " = " + qtyTemp);

        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getQuantityTemp()");
        }
        return qtyTemp;
    }

    private int getQtyWithOffset(String idProduk, String requestId, int offset) {
        int qty = 0;
        String sql =
            "SELECT c_quantity FROM app_fd_am_qty " +
            "WHERE c_id_produk=? AND c_request_id=? " +
            "ORDER BY dateCreated DESC LIMIT 1 OFFSET " + offset;

        try (Connection con = getDataSource().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, idProduk);
            ps.setString(2, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) qty = rs.getInt("c_quantity");
            }
        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getQtyWithOffset()");
        }
        return qty;
    }

    public int getStokTerkini(String idProduk) {
        int stok = 0;
        String sql = "SELECT c_stok FROM app_fd_am_manage_produk WHERE c_id_produk = ?";

        try (Connection con = getDataSource().getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, idProduk);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) stok = rs.getInt("c_stok");
            }
        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error getStokTerkini()");
        }
        return stok;
    }

    private void updateQuantityTemp(String idProduk, String requestId, int qtyTotalBaru) {
    String sql =
        "UPDATE app_fd_am_qty " +
        "SET c_quantity_temp = ? " +
        "WHERE c_id_produk = ? AND c_request_id = ?";

    try (Connection con = getDataSource().getConnection();
         PreparedStatement ps = con.prepareStatement(sql)) {

        ps.setInt(1, qtyTotalBaru);
        ps.setString(2, idProduk);
        ps.setString(3, requestId);
        ps.executeUpdate();

        LogUtil.info(getClass().getName(),
            "Quantity_temp diupdate untuk " + idProduk + " menjadi total = " + qtyTotalBaru);

        } catch (SQLException e) {
            LogUtil.error(getClass().getName(), e, "Error updateQuantityTemp()");
        }
    }

    private DataSource getDataSource() {
        return (DataSource) AppUtil.getApplicationContext()
                .getBean("setupDataSource");
    }
}
