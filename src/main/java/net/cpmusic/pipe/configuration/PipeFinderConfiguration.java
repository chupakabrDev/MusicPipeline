package net.cpmusic.pipe.configuration;

import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.pipeline.PipeFinder;
import net.cpmusic.pipe.resolver.IResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class PipeFinderConfiguration {

    @Bean
    public PipeFinder<IResolver> resolverPipeFinder(List<IResolver> recognizers) {
        return new PipeFinder<>(recognizers, "resolver");
    }

    @Bean
    public PipeFinder<IDownloader> downloaderPipeFinder(List<IDownloader> recognizers) {
        return new PipeFinder<>(recognizers, "downloader");
    }

}
