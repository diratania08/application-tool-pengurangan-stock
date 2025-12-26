package id.co.itasoft.dira.traill.plugin.we.process;

import id.co.itasoft.dira.traill.plugin.we.process.dao.PenguranganStockDao;
import id.co.itasoft.dira.traill.plugin.we.process.dao.PenguranganStockDao.DataBarangModel;
import org.joget.apps.app.service.AppService;
import org.joget.apps.app.service.AppUtil;
import org.joget.commons.util.LogUtil;
import org.joget.plugin.base.DefaultApplicationPlugin;
import org.joget.workflow.model.WorkflowAssignment;

import java.util.List;
import java.util.Map;

public class PenguranganStock extends DefaultApplicationPlugin {

    @Override
    public Object execute(Map map) {
        AppService appService = (AppService) AppUtil.getApplicationContext().getBean("appService");
        WorkflowAssignment wf = (WorkflowAssignment) map.get("workflowAssignment");
        String status = getPropertyString("Status");

        // Ambil request ID (biasanya sama dengan process origin ID)
        String requestId = appService.getOriginProcessId(wf.getProcessId());

        LogUtil.info(getClassName(), "=== [PLUGIN] Mulai proses pengurangan stok ===");
        LogUtil.info(getClassName(), "Request ID: " + requestId);
        LogUtil.info(getClassName(), "Status: " + status);

        try {
            PenguranganStockDao dao = new PenguranganStockDao();
            dao.prosesStok(requestId, status); //semua logika stok dihandle dari sini

        } catch (Exception e) {
            LogUtil.error(getClassName(), e, "Error execute() PenguranganStock");
        }

        LogUtil.info(getClassName(), "=== [PLUGIN] Selesai proses pengurangan stok ===");
        return null;
    }

    @Override
    public String getName() { return "Pengurangan Stock"; }

    @Override
    public String getVersion() { return "8.0.0"; }

    @Override
    public String getDescription() { return "Plugin pengurangan stok real-time"; }

    @Override
    public String getLabel() { return "Pengurangan Stock"; }

    @Override
    public String getClassName() { return this.getClass().getName(); }

    @Override
    public String getPropertyOptions() {
        return AppUtil.readPluginResource(getClass().getName(), "/properties/updateStok.json", null, true, null);
    }
}