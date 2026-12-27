package unit.com.ebay.cloud.reparo.yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.representer.Representer;

import com.ebay.cloud.reparo.util.CustomResolver;

public class TestYaml {

	@Test
	public void parseYaml(){
		String path = "test.yaml";
	
		InputStream inputStream = TestYaml.class.getClassLoader().getResourceAsStream(path);
		
		Yaml yamlParse = new Yaml(new SafeConstructor(), new Representer(), new DumperOptions(),
                new CustomResolver());
		Map<Object, Object> map = (Map<Object, Object>)yamlParse.load(inputStream);
		
		Object nic = map.get("nic1_vlans");
		if(nic instanceof List<?>){
			System.out.println("list");
		}
		System.out.println(nic);
	}
}
