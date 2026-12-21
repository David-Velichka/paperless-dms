package com.paperless.batch.config;

import com.paperless.batch.dal.entity.DocumentAccessEntity;
import com.paperless.batch.dal.repository.DocumentAccessRepository;
import com.paperless.batch.file.AccessLogFileArchiver;
import com.paperless.batch.mapper.DocumentAccessMapper;
import com.paperless.batch.processing.AccessLogEntryProcessor;
import com.paperless.batch.xml.AccessLogEntry;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.item.data.RepositoryItemWriter;
import org.springframework.batch.infrastructure.item.data.builder.RepositoryItemWriterBuilder;
import org.springframework.batch.infrastructure.item.xml.StaxEventItemReader;
import org.springframework.batch.infrastructure.item.xml.builder.StaxEventItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.FileSystemResource;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class AccessLogImportJobConfig {

    public static final String JOB_NAME = "accessLogImportJob";
    public static final String IMPORT_STEP_NAME = "importAccessLogStep";

    private final AccessLogImportProperties properties;
    private final JobRepository jobRepository;
    private final PlatformTransactionManager transactionManager;

    @Bean
    public Jaxb2Marshaller accessLogMarshaller() {
        Jaxb2Marshaller marshaller = new Jaxb2Marshaller();
        marshaller.setClassesToBeBound(AccessLogEntry.class);
        return marshaller;
    }

    // The concrete return type keeps ItemStream visible on the step scoped proxy, so open() is called
    @Bean
    @StepScope
    public StaxEventItemReader<AccessLogEntry> accessLogReader(
            @Value("#{jobParameters['fileName']}") String fileName, Jaxb2Marshaller accessLogMarshaller) {
        return new StaxEventItemReaderBuilder<AccessLogEntry>()
                .name("accessLogReader")
                .resource(new FileSystemResource(properties.inputDir().resolve(fileName)))
                .addFragmentRootElements("access")
                .unmarshaller(accessLogMarshaller)
                .build();
    }

    @Bean
    @StepScope
    public AccessLogEntryProcessor accessLogProcessor(
            @Value("#{jobParameters['fileName']}") String fileName,
            Validator validator, DocumentAccessMapper mapper) {
        return new AccessLogEntryProcessor(validator, mapper, fileName);
    }

    @Bean
    public RepositoryItemWriter<DocumentAccessEntity> accessLogWriter(DocumentAccessRepository repository) {
        return new RepositoryItemWriterBuilder<DocumentAccessEntity>().repository(repository).build();
    }

    @Bean
    public Step importAccessLogStep(StaxEventItemReader<AccessLogEntry> accessLogReader,
                                    AccessLogEntryProcessor accessLogProcessor,
                                    RepositoryItemWriter<DocumentAccessEntity> accessLogWriter) {
        return new StepBuilder(IMPORT_STEP_NAME, jobRepository)
                .<AccessLogEntry, DocumentAccessEntity>chunk(properties.chunkSize())
                .transactionManager(transactionManager)
                .reader(accessLogReader)
                .processor(accessLogProcessor)
                .writer(accessLogWriter)
                .build();
    }

    @Bean
    @StepScope
    public Tasklet archiveAccessLogTasklet(
            @Value("#{jobParameters['fileName']}") String fileName, AccessLogFileArchiver archiver) {
        return (contribution, chunkContext) -> {
            archiver.archive(properties.inputDir().resolve(fileName));
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    public Step archiveAccessLogStep(Tasklet archiveAccessLogTasklet) {
        return new StepBuilder("archiveAccessLogStep", jobRepository)
                .tasklet(archiveAccessLogTasklet, transactionManager)
                .build();
    }

    @Bean
    public Job accessLogImportJob(Step importAccessLogStep, Step archiveAccessLogStep) {
        return new JobBuilder(JOB_NAME, jobRepository)
                .start(importAccessLogStep)
                .next(archiveAccessLogStep)
                .build();
    }
}
