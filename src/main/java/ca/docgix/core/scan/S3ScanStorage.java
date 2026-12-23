package ca.docgix.core.scan;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

/** Bucket privé : les fichiers ne sortent que par ce service, après contrôle des droits. */
class S3ScanStorage implements ScanStorage {

    private final S3Client s3;
    private final String bucket;

    S3ScanStorage(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public void save(String key, byte[] content) {
        s3.putObject(request -> request.bucket(bucket).key(key).contentType("application/pdf")
                .serverSideEncryption(ServerSideEncryption.AES256), RequestBody.fromBytes(content));
    }

    @Override
    public byte[] read(String key) {
        return s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray();
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
