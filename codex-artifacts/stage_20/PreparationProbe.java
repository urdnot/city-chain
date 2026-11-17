import java.nio.file.*;
import java.util.*;
import com.example.citygame.benchmark.*;
import com.example.citygame.domain.model.*;
import com.example.citygame.domain.search.*;
public class PreparationProbe {
 public static void main(String[] args) throws Exception {
  Runtime r=Runtime.getRuntime();System.gc();Thread.sleep(100);long before=r.totalMemory()-r.freeMemory();
  long t=System.nanoTime();Catalog c=CatalogKt.loadCatalog(Path.of(args[0]));long loaded=System.nanoTime();
  List<City> cities=new ArrayList<>();for(BenchmarkCity b:c.getCities())cities.add(b.getCity());
  InMemoryPlayerCitiesLookup lookup=new InMemoryPlayerCitiesLookup(cities,c.getVersion(),GameLanguage.Russian);
  long end=System.nanoTime();System.gc();Thread.sleep(100);long after=r.totalMemory()-r.freeMemory();
  System.out.printf(Locale.ROOT,"{\"loadMs\":%.3f,\"lookupMs\":%.3f,\"totalMs\":%.3f,\"retainedHeapBytes\":%d,\"cities\":%d,\"names\":%d}%n",(loaded-t)/1e6,(end-loaded)/1e6,(end-t)/1e6,after-before,c.getCities().size(),c.getNameCount());
  if(lookup.findExact("москва").isEmpty())throw new AssertionError();
 }
}
