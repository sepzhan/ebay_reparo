package unit.com.ebay.cloud.reparo.impi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.heatmap.power.PWRCommand;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.interpreter.AbstractSensorInterpreter;
import com.ebay.cloud.reparo.heatmap.sensor.interpreter.DcmiPowerReadingInterpreter;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class PowerConsumptionTest {


    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }




    private String sdrTypeCheckSucceesResult = "Pwr Consumption  | 77h | ok  |  7.1 | 252 Watts\n" +
            "Input Current    | B4h | ok  | 21.96 | 18 Amps\n";

    private String sdrTypeCheckSuccessRes2 = " Current 1        | 6Ah | ok  | 10.1 | 1.60 Amps\n" +
            "Current 2        | 6Bh | ok  | 10.2 | 1.60 Amps\n" +
            "Pwr Consumption  | 77h | ok  |  7.1 | 777 Watts";


    private String sdrEntityCheckSucceesResult = "PMBUS_ALERT      | A2h | ns  | 10.18 | Event-Only\n" +
            "POWER_UNIT       | 50h | ns  | 10.16 | Event-Only\n" +
            "PSU0_CURRENT_IN  | 42h | ok  | 10.6 | 0.34 Amps\n" +
            "PSU0_CURRENT_OUT | 4Ah | ok  | 10.11 | 5.17 Amps\n" +
            "PSU0_FAN_0       | 44h | ok  | 10.8 | 4770 RPM\n" +
            "PSU0_POWER_IN    | 43h | ok  | 10.7 | 77.50 Watts\n" +
            "PSU0_POWER_OUT   | 4Bh | ok  | 10.12 | 65.10 Watts\n" +
            "PSU0_STATUS      | 41h | ok  | 10.5 | \n" +
            "PSU0_TEMP        | 45h | ok  | 10.9 | 32 degrees C\n" +
            "PSU1_CURRENT_IN  | 3Bh | ok  | 10.6 | 0.38 Amps\n" +
            "PSU1_CURRENT_OUT | 47h | ok  | 10.11 | 6.11 Amps\n" +
            "PSU1_FAN_0       | 3Dh | ok  | 10.8 | 5040 RPM\n" +
            "PSU1_POWER_IN    | 3Ch | ok  | 10.7 | 83.70 Watts\n" +
            "PSU1_POWER_OUT   | 48h | ok  | 10.12 | 74.40 Watts\n" +
            "PSU1_STATUS      | 3Ah | ok  | 10.5 | \n" +
            "PSU1_TEMP        | 3Eh | ok  | 10.9 | 34 degrees C\n" +
            "PSU_VOLTAGE_OUT  | 46h | ok  | 10.10 | 12.18 Volts\n" +
            "PSU_REDUNDANCY   | 51h | ns  | 10.17 | Event-Only\n\n\n";
    private String dcmiCheckSucceesResult = "Instantaneous power reading:                   250 Watts\n" +
            "    Minimum during sampling period:                245 Watts\n" +
            "    Maximum during sampling period:                292 Watts\n" +
            "    Average power reading over sample period:      253 Watts\n " +
            "   IPMI timestamp:                           Tue Sep  4 08:35:46 2018\n" +
            "    Sampling period:                          00300000 Milliseconds\n  " +
            "  Power reading state is:                   activated\n\n\n\n";

    private String dcmiCheckDeactivatedResult = "Instantaneous power reading:                   0 Watts\n" +
            "    Minimum during sampling period:                245 Watts\n" +
            "    Maximum during sampling period:                292 Watts\n" +
            "    Average power reading over sample period:      253 Watts\n " +
            "   IPMI timestamp:                           Tue Sep  4 08:35:46 2018\n" +
            "    Sampling period:                          00300000 Milliseconds\n  " +
            "  Power reading state is:                   deactivated\n\n\n\n";

    private String sdrEntityCheckSuccess2Result = "Temp_PSU1        | 67h | ok  | 10.1 | 43 degrees C\n" +
            "Temp_PSU2        | 68h | ok  | 10.2 | 49 degrees C\n" +
            "Fan_PSU1         | CCh | ok  | 10.1 | 13500 RPM\n" +
            "Fan_PSU2         | CDh | ok  | 10.2 | 13750 RPM\n" +
            "PSU1_Status      | DEh | ok  | 10.1 | Presence detected\n" +
            "PSU2_Status      | DFh | ok  | 10.2 | Presence detected\n" +
            "PSU1_Input       | E2h | ok  | 10.1 | 119 Watts\n" +
            "PSU2_Input       | E3h | ok  | 10.2 | 112 Watts";
    private String sdrEntityCheckSuccess3Result = "PSU1 Input       | E2h | ok  | 10.1 | 378 % Watts\n" +
            "PSU2 Input       | E3h | ok  | 10.2 | 336 % Watts\n" +
            "PSU1 Status      | E0h | ok  | 10.1 | Presence detected\n" +
            "PSU2 Status      | E1h | ok  | 10.2 | Presence detected";
    private String sdrEntityCheckSuccess4Result = " Power Supply 1   | 32h | ok  | 10.1 | Presence detected\n" +
            "PS 1 Output      | 3Ah | ok  | 10.1 | 445 Watts\n" +
            "Power Supply 2   | 33h | ok  | 10.2 | Presence detected\n" +
            "PS 2 Output      | 3Bh | ok  | 10.2 | 450 Watts";

    private String sdrTypeCheckTimeoutResult = "Error: Unable to establish IPMI v2 / RMCP+ session";
    private String sdrEntityCheckTimeoutResult = "Error: Unable to establish IPMI v2 / RMCP+ session";
    private String dcmiCheckTimeoutResult = "Error: Unable to establish IPMI v2 / RMCP+ session";



    @Test
    public void sdrTypeSuccessInterpreterTest(){
        String sku = "BD1G4-Dell-DCS8420G-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrTypeCheckSucceesResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"252.0");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void sdrEntitySuccessInterpreterTest(){
        String sku = "P3G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrEntityCheckSucceesResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"161.2");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void sdrEntitySuccess3InterpreterTest(){
        String sku = "P3G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrEntityCheckSuccess3Result,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"714.0");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void sdrEntitySuccess4InterpreterTest(){
        String sku = "P3G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrEntityCheckSuccess4Result,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"895.0");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void sdrEntitySuccess2InterpreterTest(){
        String sku = "P3G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrEntityCheckSuccess2Result,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"231.0");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void dcmiSuccessInterpreterTest(){

        String sku = "P3G6-HPE-XL170R-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(dcmiCheckSucceesResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getValue(),"250.0");
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), PowerConsumptionState.OK);
    }

    @Test
    public void dcmiSuccessDeactivatedInterpreterTest(){

        String sku = "P3G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getPowerInterpreter(PWRCommand.DCMI);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(dcmiCheckDeactivatedResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==1);
        assertTrue(filterComponentsMap.containsKey(SENSOR.PWR.getName()));
        List<SensorCollector.SensorData> parseResultList = filterComponentsMap.get(SENSOR.PWR.getName());
        assertTrue(parseResultList.size()==1);
        SensorCollector.SensorData parseResult = parseResultList.get(0);
        assertNotNull(parseResult);
        assertEquals(parseResult.getSensor(),SENSOR.PWR.getName());
        assertEquals(parseResult.getStatus(), DcmiPowerReadingInterpreter.POWER_READING_DEACTIVATED);
    }

    @Test
    public void getSkuBackupPowCommand(){
        String sku = "P3G6-HPE-XL170R-CFG";
        PWRCommand backupCommand = PWRCommand.CommandMapper.getBackupCommandBySku(sku);
        assertEquals(backupCommand,PWRCommand.SDR_ENTITY);

    }

    @Test
    public void sdrEntityFailureInterpreterTest(){
        String sku = "BD3G6-Hyve-Rigel-HS9216-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrEntityCheckTimeoutResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==0);
    }

    @Test
    public void sdrTypeFailureInterpreterTest(){
        String sku = "BD5G5-Dell-DCSFS3500-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(sdrTypeCheckTimeoutResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==0);
    }

    @Test
    public void dcmiFailureInterpreterTest(){
        String sku = "P1G6-SMC-6029TP-CFG";
        AbstractSensorInterpreter interpreter = AbstractSensorInterpreter.getInterpreter(SENSOR.PWR,sku);
        Map<String, List<SensorCollector.SensorData>> filterComponentsMap = new HashMap<>();
        interpreter.interpretSensorValue(dcmiCheckTimeoutResult,"",filterComponentsMap, null);
        assertTrue(filterComponentsMap.size()==0);
    }
}
